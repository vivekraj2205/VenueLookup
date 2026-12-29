package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.repository.UserRepository;
import com.venuelookup.users.service.JwtTokenService;
import com.venuelookup.venues.entity.VenueStatus;
import com.venuelookup.venues.repository.VenueModerationEventRepository;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminVenueModerationIT {

	private static final String JWT_SECRET = generateJwtSecret();

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
			.withDatabaseName("venue_lookup_moderation_test")
			.withUsername("test_runner")
			.withPassword(UUID.randomUUID().toString());

	@LocalServerPort
	private int port;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private JwtTokenService jwtTokenService;

	@Autowired
	private VenueModerationEventRepository moderationEventRepository;

	private final HttpClient httpClient = HttpClient.newHttpClient();

	@DynamicPropertySource
	static void configureProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
		registry.add("app.security.jwt.secret-base64", () -> JWT_SECRET);
		registry.add("app.security.jwt.issuer", () -> "VenueLookup integration tests");
		registry.add("app.security.jwt.access-token-ttl", () -> "PT15M");
	}

	@Test
	void ownerSubmissionCanBeApprovedAndPublishedWithAuditHistory() throws Exception {
		String ownerEmail = "owner-" + UUID.randomUUID() + "@example.test";
		HttpResponse<String> registration = post("/api/v1/auth/register", """
				{"email":"%s","password":"correct horse battery staple","displayName":"Test Owner","role":"OWNER","businessName":"Test Venue Co"}
				""".formatted(ownerEmail), null);
		assertEquals(201, registration.statusCode());
		String ownerToken = jsonString(registration.body(), "accessToken");

		HttpResponse<String> creation = post("/api/v1/owner/venues", """
				{
				  "name":"Moderation flow %s",
				  "type":"Event space",
				  "address":"123 Main St",
				  "city":"Austin",
				  "state":"TX",
				  "country":"US",
				  "description":"A listing created for the moderation integration test.",
				  "pricing":"HOUR",
				  "price":125.00,
				  "discount":0,
				  "capacity":60,
				  "indoor":true,
				  "eventTypes":["Birthday"],
				  "amenities":[]
				}
				""".formatted(UUID.randomUUID()), ownerToken);
		assertEquals(201, creation.statusCode(), creation.body());
		UUID venueId = UUID.fromString(jsonString(creation.body(), "id"));
		assertEquals(VenueStatus.PENDING.name(), jsonString(creation.body(), "status"));
        assertEquals("US",jsonString(creation.body(),"country"));
        assertEquals(404,get("/api/v1/venues/"+venueId+"?country=US",null).statusCode());

		HttpResponse<String> imageUpload = uploadImage(venueId, ownerToken);
		assertEquals(201, imageUpload.statusCode(), imageUpload.body());
		assertTrue(imageUpload.body().contains("\"altText\":\"Test listing image\""));

		HttpResponse<String> ownerAdminList = get("/api/v1/admin/venues?status=PENDING", ownerToken);
		assertEquals(403, ownerAdminList.statusCode());

		String adminToken = adminToken();
		HttpResponse<String> pendingList = get("/api/v1/admin/venues?status=PENDING", adminToken);
		assertEquals(200, pendingList.statusCode(), pendingList.body());
		assertTrue(pendingList.body().contains("Moderation flow"));

		HttpResponse<String> approval = post(
				"/api/v1/admin/venues/" + venueId + "/approve", "", adminToken);
		assertEquals(200, approval.statusCode(), approval.body());
		assertEquals(VenueStatus.APPROVED.name(), jsonString(approval.body(), "status"));
		assertEquals(1, moderationEventRepository.findAllByVenue_IdOrderByCreatedAtAsc(venueId).size());

		HttpResponse<String> publicSearch = get("/api/v1/venues?city=Austin&country=US", null);
		assertEquals(200, publicSearch.statusCode(), publicSearch.body());
		assertTrue(publicSearch.body().contains("Moderation flow"));
        assertTrue(get("/api/v1/venues/shortlist?city=Austin&state=TX&guestCount=20",null).body().contains(venueId.toString()));

		HttpResponse<String> invalidTransition = post(
				"/api/v1/admin/venues/" + venueId + "/reject",
				"{\"reason\":\"This is no longer pending\"}",
				adminToken);
		assertEquals(409, invalidTransition.statusCode());
		assertEquals(1, moderationEventRepository.findAllByVenue_IdOrderByCreatedAtAsc(venueId).size());
	}

	private String adminToken() {
		User admin = userRepository.save(new User(
				"admin-" + UUID.randomUUID() + "@example.test",
				"Integration Admin",
				passwordEncoder.encode(UUID.randomUUID().toString()),
				UserRole.ADMIN));
		return jwtTokenService.issue(admin).value();
	}

	private HttpResponse<String> post(String path, String json, String token) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder()
				.uri(URI.create("http://localhost:" + port + path))
				.header("Content-Type", "application/json");
		if (token != null) {
			builder.header("Authorization", "Bearer " + token);
		}
		return httpClient.send(
				builder.POST(HttpRequest.BodyPublishers.ofString(json)).build(),
				HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> get(String path, String token) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder()
				.uri(URI.create("http://localhost:" + port + path));
		if (token != null) {
			builder.header("Authorization", "Bearer " + token);
		}
		return httpClient.send(builder.GET().build(), HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> uploadImage(UUID venueId, String token) throws Exception {
		String boundary = "VenueLookup-" + UUID.randomUUID();
		byte[] image = pngImage();
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		body.write(("--" + boundary + "\r\n"
				+ "Content-Disposition: form-data; name=\"altText\"\r\n\r\n"
				+ "Test listing image\r\n"
				+ "--" + boundary + "\r\n"
				+ "Content-Disposition: form-data; name=\"file\"; filename=\"misleading.txt\"\r\n"
				+ "Content-Type: text/plain\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
		body.write(image);
		body.write(("\r\n--" + boundary + "--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
		HttpRequest request = HttpRequest.newBuilder()
				.uri(URI.create("http://localhost:" + port + "/api/v1/owner/venues/" + venueId + "/images"))
				.header("Authorization", "Bearer " + token)
				.header("Content-Type", "multipart/form-data; boundary=" + boundary)
				.POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
				.build();
		return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
	}

	private byte[] pngImage() throws IOException {
		BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		if (!ImageIO.write(image, "png", output)) {
			throw new IOException("PNG writer unavailable");
		}
		return output.toByteArray();
	}

	private static String jsonString(String json, String property) {
		Matcher matcher = Pattern.compile("\"" + property + "\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
		if (!matcher.find()) {
			throw new AssertionError("Response did not contain " + property);
		}
		return matcher.group(1);
	}

	private static String generateJwtSecret() {
		byte[] secret = new byte[32];
		new SecureRandom().nextBytes(secret);
		return Base64.getEncoder().encodeToString(secret);
	}
}
