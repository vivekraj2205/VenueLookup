package com.venuelookup.users;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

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
import com.venuelookup.users.repository.UserRepository;
import com.venuelookup.users.repository.VenueOwnerProfileRepository;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthFlowIT {

	private static final String JWT_SECRET = generateJwtSecret();

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
			.withDatabaseName("venue_lookup_auth_test")
			.withUsername("test_runner")
			.withPassword(UUID.randomUUID().toString());

	@LocalServerPort
	private int port;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private VenueOwnerProfileRepository ownerProfileRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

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
	void ownerCanRegisterLoginAndReadOwnIdentity() throws Exception {
		String email = "owner-" + UUID.randomUUID() + "@example.test";
		HttpResponse<String> registration = post("/api/v1/auth/register", """
				{"email":"%s","password":"correct horse battery staple","displayName":"Test Owner","role":"OWNER","businessName":"Test Venue Co"}
				""".formatted(email));

		assertEquals(201, registration.statusCode());
		assertTrue(registration.body().contains("\"role\":\"OWNER\""));
		assertTrue(registration.body().contains("\"accessToken\":\""));
		User owner = userRepository.findByEmailIgnoreCase(email).orElseThrow();
		assertTrue(passwordEncoder.matches("correct horse battery staple", owner.getPasswordHash()));
		assertTrue(ownerProfileRepository.existsByUser_Id(owner.getId()));
		String token = jsonString(registration.body(), "accessToken");

		HttpResponse<String> login = post("/api/v1/auth/login", """
				{"email":"%s","password":"correct horse battery staple"}
				""".formatted(email));
		assertEquals(200, login.statusCode());

		HttpResponse<String> identity = get("/api/v1/auth/me", token);
		assertEquals(200, identity.statusCode());
		assertTrue(identity.body().contains(email));
		assertTrue(identity.body().contains("\"role\":\"OWNER\""));
	}

	@Test
	void adminCannotSelfRegisterAndLoginFailureDoesNotRevealAccountExistence() throws Exception {
		HttpResponse<String> forbiddenRegistration = post("/api/v1/auth/register", """
				{"email":"admin@example.test","password":"correct horse battery staple","displayName":"Admin","role":"ADMIN"}
				""");
		assertEquals(400, forbiddenRegistration.statusCode());
		assertTrue(forbiddenRegistration.body().contains("\"field\":\"role\""));

		HttpResponse<String> missingBusinessName = post("/api/v1/auth/register", """
				{"email":"owner@example.test","password":"correct horse battery staple","displayName":"Test Owner","role":"OWNER"}
				""");
		assertEquals(400, missingBusinessName.statusCode());
		assertTrue(missingBusinessName.body().contains("\"field\":\"businessName\""));

		String existingEmail = "customer-" + UUID.randomUUID() + "@example.test";
		HttpResponse<String> registration = post("/api/v1/auth/register", """
				{"email":"%s","password":"correct horse battery staple","displayName":"Test Customer","role":"CUSTOMER"}
				""".formatted(existingEmail));
		assertEquals(201, registration.statusCode());

		HttpResponse<String> badPassword = post("/api/v1/auth/login", """
				{"email":"%s","password":"incorrect password"}
				""".formatted(existingEmail));
		HttpResponse<String> missingAccount = post("/api/v1/auth/login", """
				{"email":"missing-%s@example.test","password":"incorrect password"}
				""".formatted(UUID.randomUUID()));
		assertEquals(401, badPassword.statusCode());
		assertEquals(badPassword.body(), missingAccount.body());
		assertTrue(badPassword.body().contains("Invalid email or password"));

		HttpResponse<String> unauthenticatedIdentity = get("/api/v1/auth/me", null);
		assertEquals(401, unauthenticatedIdentity.statusCode());
		assertTrue(unauthenticatedIdentity.headers().firstValue("Content-Type").orElse("")
				.startsWith("application/problem+json"));
	}

	@Test
	void repeatedFailedLoginAttemptsReturnRetryAfterProblemDetails() throws Exception {
		String email = "throttled-" + UUID.randomUUID() + "@example.test";
		for (int attempt = 0; attempt < 5; attempt++) {
			HttpResponse<String> denied = post("/api/v1/auth/login", """
					{"email":"%s","password":"incorrect password"}
					""".formatted(email));
			assertEquals(401, denied.statusCode());
		}

		HttpResponse<String> throttled = post("/api/v1/auth/login", """
				{"email":"%s","password":"incorrect password"}
				""".formatted(email));
		assertEquals(429, throttled.statusCode());
		assertTrue(throttled.headers().firstValue("Retry-After").isPresent());
		assertTrue(throttled.body().contains("\"code\":\"login_throttled\""));
	}

	private HttpResponse<String> post(String path, String json) throws Exception {
		HttpRequest request = HttpRequest.newBuilder()
				.uri(URI.create("http://localhost:" + port + path))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(json))
				.build();
		return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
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
