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

	@Test
	void rejectsPublishedLayoutAndCateringConflictsButLeavesUnknownsOpen() throws Exception {
		String token = register(UUID.randomUUID() + "@example.test");
		UUID venue = seedVenue("APPROVED");
		UUID pending = seedVenue("PENDING");
		String source = "https://example.test/rental-guide";
		String query = """
				INSERT INTO venue_fit_facts (venue_id, banquet_capacity, standing_capacity, capacity_source_url, reviewed_on)
				VALUES (?, 24, 65, ?, CURRENT_DATE)
				""";
		jdbc.update(query, venue, source);
		jdbc.update(query, pending, source);

		var facts = call("GET", "/api/v1/venues/" + venue + "/fit-facts", null, null);
		assertEquals(200, facts.statusCode());
		assertEquals(24, json.readTree(facts.body()).get("banquetCapacity").asInt());
		assertEquals(source, json.readTree(facts.body()).get("capacitySourceUrl").asText());
		assertEquals(404, call("GET", "/api/v1/venues/" + pending + "/fit-facts", null, null).statusCode());

		String banquet = draft(venue, 30, true, 7);
		String standing = banquet.replace("BANQUET", "STANDING");
		assertEquals(422, call("PUT", PATH, token, banquet).statusCode());
		var saved = call("PUT", PATH, token, standing);
		assertEquals(200, saved.statusCode(), saved.body());
		jdbc.update("""
				UPDATE venue_fit_facts SET outside_catering_policy = 'NOT_ALLOWED', catering_source_url = ?
				WHERE venue_id = ?
				""", source, venue);
		assertEquals(422, call("PUT", PATH, token, standing).statusCode());
		assertEquals(saved.body(), call("GET", PATH, token, null).body());
	}

	@Test
	void catalogueSearchUsesPublicFactsAndRanksKnownFitAheadOfUnknowns() throws Exception {
		UUID known = seedVenue("APPROVED");
		UUID tooSmallForBanquet = seedVenue("APPROVED");
		UUID cateringBlocked = seedVenue("APPROVED");
		UUID unknown = seedVenue("APPROVED");
		UUID pending = seedVenue("PENDING");
		UUID generalTooSmall = seedVenue("APPROVED");
		for (UUID venue : new UUID[]{known, tooSmallForBanquet, cateringBlocked, unknown, pending, generalTooSmall}) {
			jdbc.update("UPDATE venues SET city = ? WHERE id = ?", "O'Fallon", venue);
		}
		jdbc.update("UPDATE venues SET capacity=20 WHERE id=?", generalTooSmall);
		String facts = """
				INSERT INTO venue_fit_facts (venue_id,banquet_capacity,capacity_source_url,outside_catering_policy,catering_source_url,reviewed_on)
				VALUES (?,?,'https://example.test/seating',?,'https://example.test/catering',CURRENT_DATE)
				""";
		jdbc.update(facts, known, 40, "ALLOWED");
		jdbc.update(facts, tooSmallForBanquet, 24, "ALLOWED");
		jdbc.update(facts, cateringBlocked, 50, "NOT_ALLOWED");
		jdbc.update(facts, pending, 50, "ALLOWED");
		String search = "/api/v1/venues/shortlist?city=O%27Fallon&layout=BANQUET&outsideCateringRequired=true&guestCount=";
		var response = call("GET", search + "30", null, null);
		assertEquals(200, response.statusCode(), response.body());
		var matches = json.readTree(response.body());
		assertEquals(2, matches.size());
		assertEquals(known.toString(), matches.get(0).get("venueId").asText());
		assertEquals(false, matches.get(0).get("needsConfirmation").asBoolean());
		assertEquals(unknown.toString(), matches.get(1).get("venueId").asText());
		assertEquals(true, matches.get(1).get("needsConfirmation").asBoolean());
		assertEquals(false, matches.get(0).has("email"));
		assertEquals(false, matches.get(0).has("ownerProfile"));
		assertEquals(400, call("GET", search + "0", null, null).statusCode());
		assertEquals(400, call("GET", search + "10001", null, null).statusCode());
		assertEquals(400, call("GET", "/api/v1/venues/shortlist?city=O%27Fallon&layout=UNKNOWN&guestCount=30", null, null).statusCode());
	}

	@Test
	void conditionalCateringIsProvisionalAndPublicFactsStayCurrentAcrossDraftSessions() throws Exception {
		UUID venue = seedVenue("APPROVED");
		jdbc.update("UPDATE venues SET capacity=475, city='LibraryTest' WHERE id=?", venue);
		String condition = "Insurance certificates due 30 days before the event.";
		jdbc.update("""
				INSERT INTO venue_fit_facts (venue_id,banquet_capacity,capacity_source_url,
				outside_catering_policy,catering_source_url,catering_conditions,reviewed_on)
				VALUES (?,230,'https://example.test/seating','ALLOWED','https://example.test/policy',?,CURRENT_DATE)
				""", venue, condition);
		String search = "/api/v1/venues/shortlist?city=LibraryTest&outsideCateringRequired=true&layout=";
		var matches = json.readTree(call("GET", search+"BANQUET&guestCount=200", null, null).body());
		assertEquals(1, matches.size());
		assertEquals(true, matches.get(0).get("needsConfirmation").asBoolean());
		assertEquals(condition, matches.get(0).get("facts").get("cateringConditions").asText());
		assertEquals(0, json.readTree(call("GET", search+"BANQUET&guestCount=231", null, null).body()).size());
		matches = json.readTree(call("GET", search+"STANDING&guestCount=200", null, null).body());
		assertEquals(1, matches.size());
		assertEquals(true, matches.get(0).get("needsConfirmation").asBoolean());
		assertEquals(true, matches.get(0).get("facts").get("standingCapacity").isNull());
		String email = UUID.randomUUID()+"@example.test";
		String customer = register(email);
		String other = register(UUID.randomUUID()+"@example.test");
		assertEquals(422, call("PUT", PATH, customer, draft(venue,231,true,7)).statusCode());
		assertEquals(200, call("PUT", PATH, customer, draft(venue,200,true,7)).statusCode());
		assertEquals(404, call("GET", PATH, other, null).statusCode());
		assertEquals(200, call("GET", PATH, customer, null).statusCode());
		jdbc.update("UPDATE venue_fit_facts SET catering_conditions=? WHERE venue_id=?", "Updated condition", venue);
		var reopenedFacts = json.readTree(call("GET", "/api/v1/venues/"+venue+"/fit-facts", null, null).body());
		assertEquals("Updated condition", reopenedFacts.get("cateringConditions").asText());
	}

	@Test
	void shortlistCombinesAllStructuredListingFiltersAndReportsOnlyAppliedMatches() throws Exception {
		UUID match = seedVenue("APPROVED");
		UUID missingAmenity = seedVenue("APPROVED");
		UUID wrongEvent = seedVenue("APPROVED");
		UUID wrongSpace = seedVenue("APPROVED");
		UUID pending = seedVenue("PENDING");
		for (UUID id : new UUID[]{match, missingAmenity, wrongEvent, wrongSpace, pending}) {
			jdbc.update("UPDATE venues SET city = 'Hyderabad' WHERE id = ?", id);
			jdbc.update("INSERT INTO venue_event_types (venue_id,event_type) VALUES (?,?)",
					id, id.equals(wrongEvent) ? "Wedding" : "Corporate Event");
			jdbc.update("INSERT INTO venue_amenities (id,venue_id,amenity_name) VALUES (?,?,'Parking')", UUID.randomUUID(), id);
			if (!id.equals(missingAmenity)) {
				jdbc.update("INSERT INTO venue_amenities (id,venue_id,amenity_name) VALUES (?,?,'Wi-Fi')", UUID.randomUUID(), id);
			}
		}
		jdbc.update("UPDATE venues SET indoor=false WHERE id=?", wrongSpace);
		String query = "/api/v1/venues/shortlist?city=Hyderabad&guestCount=60&event=Corporate%20Event&space=indoor&amenities=Parking&amenities=Wi-Fi";
		var response = call("GET", query, null, null);
		assertEquals(200, response.statusCode(), response.body());
		var rows = json.readTree(response.body());
		assertEquals(1, rows.size(), response.body());
		assertEquals(match.toString(), rows.get(0).get("venueId").asText());
		assertEquals("Corporate Event", rows.get(0).get("matchedEvent").asText());
		assertEquals("indoor", rows.get(0).get("matchedSpace").asText());
		assertEquals(2, rows.get(0).get("matchedAmenities").size());
		assertEquals(400, call("GET", query.replace("Wi-Fi","unknown"), null, null).statusCode());
		assertEquals(400, call("GET", query.replace("Corporate%20Event","not-valid"), null, null).statusCode());
		assertEquals(400, call("GET", query + "&amenities=" + "Parking&amenities=".repeat(10) + "Parking", null, null).statusCode());
		assertEquals(0, json.readTree(call("GET", query.replace("Hyderabad", "Hyderabad%27%20OR%20%271%27%3D%271"), null, null).body()).size());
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
