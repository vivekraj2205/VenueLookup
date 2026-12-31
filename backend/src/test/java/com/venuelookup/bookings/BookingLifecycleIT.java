package com.venuelookup.bookings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.venuelookup.bookings.entity.BookingStatus;
import com.venuelookup.bookings.repository.BookingEventRepository;
import com.venuelookup.bookings.repository.BookingRequestRepository;
import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.repository.UserRepository;
import com.venuelookup.users.service.JwtTokenService;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BookingLifecycleIT {

	private static final String JWT_SECRET = generateJwtSecret();

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
			.withDatabaseName("venue_lookup_booking_test")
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
	private BookingRequestRepository bookingRepository;

	@Autowired
	private BookingEventRepository bookingEventRepository;

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	private final HttpClient httpClient = HttpClient.newHttpClient();

	@DynamicPropertySource
	static void configureProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
		registry.add("app.security.jwt.secret-base64", () -> JWT_SECRET);
		registry.add("app.security.jwt.issuer", () -> "VenueLookup booking integration tests");
		registry.add("app.security.jwt.access-token-ttl", () -> "PT15M");
	}

	@RepeatedTest(5)
	void onlyOneOverlappingPendingRequestCanBeAcceptedAndLoserCanCancel() throws Exception {
		String ownerToken = register("OWNER", "Owner", "Test Venue Co");
		String customerOneToken = register("CUSTOMER", "Customer One", null);
		String customerTwoToken = register("CUSTOMER", "Customer Two", null);
		UUID venueId = createAndApproveVenue(ownerToken);
		String date = LocalDate.now(ZoneId.of("America/Chicago")).plusDays(2).toString();
		String firstBookingId = jsonString(post(
				"/api/v1/bookings",
				bookingBody(venueId, date, "16:00", "18:00"),
				customerOneToken).body(), "id");
		String secondBookingId = jsonString(post(
				"/api/v1/bookings",
				bookingBody(venueId, date, "17:00", "19:00"),
				customerTwoToken).body(), "id");

		CompletableFuture<HttpResponse<String>> firstAccept = CompletableFuture.supplyAsync(() ->
				postUnchecked("/api/v1/bookings/" + firstBookingId + "/accept", "{}", ownerToken));
		CompletableFuture<HttpResponse<String>> secondAccept = CompletableFuture.supplyAsync(() ->
				postUnchecked("/api/v1/bookings/" + secondBookingId + "/accept", "{}", ownerToken));
		HttpResponse<String> first = firstAccept.get();
		HttpResponse<String> second = secondAccept.get();

		assertEquals(1, List.of(first, second).stream().filter(response -> response.statusCode() == 200).count(),
				() -> "Acceptance status codes: " + first.statusCode() + ", " + second.statusCode());
		assertEquals(1, List.of(first, second).stream().filter(response -> response.statusCode() == 409).count(),
				() -> "Acceptance status codes: " + first.statusCode() + ", " + second.statusCode());
		HttpResponse<String> acceptedResponse = first.statusCode() == 200 ? first : second;
		HttpResponse<String> conflictedResponse = first.statusCode() == 409 ? first : second;
		assertTrue(conflictedResponse.body().contains("\"code\":\"slot_unavailable\""));
		UUID acceptedId = UUID.fromString(jsonString(acceptedResponse.body(), "id"));
		UUID pendingId = UUID.fromString(
				acceptedId.toString().equals(firstBookingId) ? secondBookingId : firstBookingId);
		assertEquals(BookingStatus.ACCEPTED, bookingRepository.findById(acceptedId).orElseThrow().getStatus());
		assertEquals(BookingStatus.PENDING, bookingRepository.findById(pendingId).orElseThrow().getStatus());
		assertEquals(1, bookingEventRepository.findAllByBookingRequest_IdOrderByCreatedAtAsc(acceptedId).size());

		SessionFactory sessionFactory = entityManagerFactory.unwrap(SessionFactory.class);
		sessionFactory.getStatistics().setStatisticsEnabled(true);
		sessionFactory.getStatistics().clear();
		HttpResponse<String> ownerList = get("/api/v1/owner/bookings", ownerToken);
		assertEquals(200, ownerList.statusCode(), ownerList.body());
		assertTrue(ownerList.body().contains("\"conflictsWithAccepted\":true"));
		assertTrue(ownerList.body().contains("Customer One") || ownerList.body().contains("Customer Two"));
		assertTrue(sessionFactory.getStatistics().getPrepareStatementCount() <= 6,
				"Owner booking page should batch-load venue and conflict data");

		String loserToken = acceptedId.toString().equals(firstBookingId) ? customerTwoToken : customerOneToken;
		HttpResponse<String> availability = get(
				"/api/v1/venues/" + venueId + "/availability?from=" + date + "&to=" + date,
				null);
		assertEquals(200, availability.statusCode(), availability.body());
		assertTrue(availability.body().contains("\"date\":\"" + date + "\""));
		assertFalse(availability.body().contains(firstBookingId));
		assertFalse(availability.body().contains(secondBookingId));
		assertFalse(availability.body().contains("customer@example.test"));

		HttpResponse<String> ownerDetail = get("/api/v1/bookings/" + acceptedId, ownerToken);
		assertEquals(200, ownerDetail.statusCode(), ownerDetail.body());
		assertTrue(ownerDetail.body().contains("\"email\":\"customer"));
		HttpResponse<String> hiddenDetail = get("/api/v1/bookings/" + acceptedId, loserToken);
		assertEquals(404, hiddenDetail.statusCode(), hiddenDetail.body());

		HttpResponse<String> cancellation = post(
				"/api/v1/bookings/" + pendingId + "/cancel", "{}", loserToken);
		assertEquals(200, cancellation.statusCode(), cancellation.body());
		assertEquals(BookingStatus.CANCELLED, bookingRepository.findById(pendingId).orElseThrow().getStatus());
		assertEquals(1, bookingEventRepository.findAllByBookingRequest_IdOrderByCreatedAtAsc(pendingId).size());
		HttpResponse<String> customerList = get("/api/v1/bookings/mine", loserToken);
		assertEquals(200, customerList.statusCode(), customerList.body());
		assertTrue(customerList.body().contains("\"status\":\"CANCELLED\""));
		assertTrue(customerList.body().contains("\"ownerBusinessName\":\"Test Venue Co\""));
	}

	private UUID createAndApproveVenue(String ownerToken) throws Exception {
		HttpResponse<String> created = post("/api/v1/owner/venues", """
				{
				  "name":"Booking flow %s",
				  "type":"Event space",
				  "address":"123 Main St",
				  "city":"Austin",
				  "state":"TX",
				  "description":"A listing created for the booking integration test.",
				  "pricing":"HOUR",
				  "price":125.00,
				  "discount":0,
				  "capacity":60,
				  "indoor":true,
				  "eventTypes":["Birthday"],
				  "amenities":[]
				}
				""".formatted(UUID.randomUUID()), ownerToken);
		assertEquals(201, created.statusCode(), created.body());
		UUID venueId = UUID.fromString(jsonString(created.body(), "id"));
		User admin = userRepository.save(new User(
				"admin-" + UUID.randomUUID() + "@example.test",
				"Integration Admin",
				passwordEncoder.encode(UUID.randomUUID().toString()),
				UserRole.ADMIN));
		String adminToken = jwtTokenService.issue(admin).value();
		HttpResponse<String> approved = post(
				"/api/v1/admin/venues/" + venueId + "/approve", "", adminToken);
		assertEquals(200, approved.statusCode(), approved.body());
		return venueId;
	}

	private String register(String role, String displayName, String businessName) throws Exception {
		String email = role.toLowerCase() + "-" + UUID.randomUUID() + "@example.test";
		String body = businessName == null
				? """
				  {"email":"%s","password":"correct horse battery staple","displayName":"%s","role":"%s"}
				  """.formatted(email, displayName, role)
				: """
				  {"email":"%s","password":"correct horse battery staple","displayName":"%s","role":"%s","businessName":"%s"}
				  """.formatted(email, displayName, role, businessName);
		HttpResponse<String> response = post("/api/v1/auth/register", body, null);
		assertEquals(201, response.statusCode(), response.body());
		return jsonString(response.body(), "accessToken");
	}

	private String bookingBody(UUID venueId, String date, String start, String end) {
		return """
				{"venueId":"%s","date":"%s","start":"%s","end":"%s","guests":20,"event":"Birthday","message":""}
				""".formatted(venueId, date, start, end);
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
		HttpRequest request = builder.GET().build();
		return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> postUnchecked(String path, String json, String token) {
		try {
			return post(path, json, token);
		}
		catch (Exception exception) {
			throw new IllegalStateException(exception);
		}
	}

	private static String jsonString(String json, String property) {
		java.util.regex.Matcher matcher = java.util.regex.Pattern
				.compile("\"" + property + "\"\\s*:\\s*\"([^\"]+)\"")
				.matcher(json);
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
