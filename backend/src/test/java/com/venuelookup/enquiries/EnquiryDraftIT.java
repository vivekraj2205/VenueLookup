package com.venuelookup.enquiries;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import tools.jackson.databind.ObjectMapper;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EnquiryDraftIT {

	private static final String PATH = "/api/v1/enquiry-draft";

	@Container
	private static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:17-alpine")
			.withPassword(UUID.randomUUID().toString());

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		byte[] secret = new byte[32];
		new SecureRandom().nextBytes(secret);
		registry.add("spring.datasource.url", DB::getJdbcUrl);
		registry.add("spring.datasource.username", DB::getUsername);
		registry.add("spring.datasource.password", DB::getPassword);
		registry.add("app.security.jwt.secret-base64", () -> Base64.getEncoder().encodeToString(secret));
	}

	@Autowired JdbcTemplate jdbc;
	@Autowired ObjectMapper json;
	@LocalServerPort int port;

	@Test
	void savesOnlyWithConsentAndFitAndKeepsDraftPrivateAcrossSessions() throws Exception {
		String aliceEmail = UUID.randomUUID() + "@example.test";
		String alice = register(aliceEmail);
		String bob = register(UUID.randomUUID() + "@example.test");
		UUID approved = seedVenue("APPROVED");
		UUID pending = seedVenue("PENDING");

		assertEquals(401, call("GET", PATH, null, null).statusCode());
		assertEquals(400, call("PUT", PATH, alice, draft(approved, 60, false, 7)).statusCode());
		assertEquals(400, call("PUT", PATH, alice, draft(approved, 60, true, -7)).statusCode());
		assertEquals(422, call("PUT", PATH, alice, draft(pending, 60, true, 7)).statusCode());
		assertEquals(422, call("PUT", PATH, alice, draft(approved, 81, true, 7)).statusCode());
		assertEquals(404, call("GET", PATH, alice, null).statusCode());

		String payload = draft(approved, 80, true, 7);
		var saved = call("PUT", PATH, alice, payload);
		assertEquals(200, saved.statusCode(), saved.body());
		assertEquals("BANQUET", json.readTree(saved.body()).get("layout").asText());
		assertEquals(true, json.readTree(saved.body()).get("outsideCateringRequired").asBoolean());
		assertEquals(saved.body(), call("PUT", PATH, alice, payload).body());
		String otherSession = token(call("POST", "/api/v1/auth/login", null,
				"{\"email\":\"%s\",\"password\":\"not-a-real-password-123\"}".formatted(aliceEmail)), 200);
		assertEquals(saved.body(), call("GET", PATH, otherSession, null).body());
		assertEquals(404, call("GET", PATH, bob, null).statusCode());
		assertEquals(204, call("DELETE", PATH, bob, null).statusCode());
		assertEquals(saved.body(), call("GET", PATH, alice, null).body());
		assertEquals(204, call("DELETE", PATH, otherSession, null).statusCode());
		assertEquals(404, call("GET", PATH, alice, null).statusCode());
		assertNotEquals(saved.body(), call("PUT", PATH, alice, payload).body());
	}

	private String register(String email) throws Exception {
		return token(call("POST", "/api/v1/auth/register", null, """
				{"email":"%s","password":"not-a-real-password-123","displayName":"Test Planner","role":"CUSTOMER"}
				""".formatted(email)), 201);
	}

	private String token(HttpResponse<String> response, int status) throws Exception {
		assertEquals(status, response.statusCode(), response.body());
		return json.readTree(response.body()).get("accessToken").asText();
	}

	private UUID seedVenue(String status) {
		UUID owner = UUID.randomUUID(), profile = UUID.randomUUID(), venue = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id,email,display_name,role) VALUES (?,?,?,'OWNER')",
				owner, owner + "@example.test", "Test Owner");
		jdbc.update("INSERT INTO venue_owner_profiles (id,user_id,business_name) VALUES (?,?,?)",
				profile, owner, "Test Venue Co");
		jdbc.update("""
				INSERT INTO venues (id,owner_profile_id,name,venue_type,street_address,city,state_code,
					description,pricing_unit,price,capacity,indoor,status)
				VALUES (?, ?, ?, 'Loft', '100 Test Ave', 'Austin', 'TX', 'Fixture', 'HOUR', 100, 80, true, ?)
				""", venue, profile, "Fixture " + venue, status);
		return venue;
	}

	private String draft(UUID venue, int guests, boolean agreed, int days) {
		return """
				{"venueId":"%s","eventDate":"%s","guestCount":%d,"agreedToSave":%s,"layout":"BANQUET","outsideCateringRequired":true}
				""".formatted(venue, LocalDate.now().plusDays(days), guests, agreed);
	}

	private HttpResponse<String> call(String method, String path, String token, String body) throws Exception {
		var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
				.header("Content-Type", "application/json");
		if (token != null) builder.header("Authorization", "Bearer " + token);
		return HttpClient.newHttpClient().send(builder.method(method, body == null
				? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(),
				HttpResponse.BodyHandlers.ofString());
	}
}
