package com.venuelookup.enquiries;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void confirmationNeedsAreBoundedPrivateAndExactInReviewRetry() throws Exception {
        String alice = register(UUID.randomUUID() + "@example.test");
        UUID venue = seedVenue("APPROVED");
        String base = draft(venue, 60, true, 7);
        String extras = "[\"food or refreshments\",\"DJ or live music\"]";
        String payload = base.strip().replaceFirst("}$", ",\"confirmationNeeds\":" + extras + "}");
        assertEquals(400, call("PUT", PATH, alice, payload.replace("DJ or live music", "private text")).statusCode());
        assertEquals(400, call("PUT", PATH, alice, payload.replace("DJ or live music", "food or refreshments")).statusCode());
        var saved = call("PUT", PATH, alice, payload);
        assertEquals(200, saved.statusCode(), saved.body());
        var d = json.readTree(saved.body());
        assertEquals("DJ or live music", d.get("confirmationNeeds").get(0).asText());
        assertEquals(saved.body(), call("GET", PATH, alice, null).body());
        String request = """
                {"requestKey":"%s","draftReference":"%s","venueId":"%s","eventDate":"%s",
                 "guestCount":60,"layout":"BANQUET","outsideCateringRequired":true,"agreedToInternalReview":true,
                 "confirmationNeeds":%s}
                """.formatted(UUID.randomUUID(),d.get("reference").asText(),venue,LocalDate.now().plusDays(7),extras);
        String wrong = request.replace(extras,"[]");
        assertEquals(409,call("POST","/api/v1/enquiry-review",alice,wrong).statusCode());
        var queued = call("POST","/api/v1/enquiry-review",alice,request);
        assertEquals(200,queued.statusCode(),queued.body());
        assertEquals(queued.body(),call("POST","/api/v1/enquiry-review",alice,request).body());
        assertEquals(409,call("POST","/api/v1/enquiry-review",alice,wrong).statusCode());
        assertEquals(200,call("PUT",PATH,alice,base).statusCode());
        assertEquals(queued.body(),call("GET","/api/v1/enquiry-review",alice,null).body());
        String ref = json.readTree(queued.body()).get("reference").asText();
        assertEquals(204,call("DELETE","/api/v1/enquiry-review/"+ref,alice,null).statusCode());
        assertEquals(0,jdbc.queryForObject("SELECT cardinality(confirmation_needs) FROM enquiry_review_requests WHERE reference=?",Integer.class,UUID.fromString(ref)));
    }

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

    @Test
    void expandedCandidatePoolUsesSameEligibilityAndBoundedPublicProjection() throws Exception {
        String city = "Pool" + UUID.randomUUID().toString().substring(0, 8);
        for (int i = 0; i < 92; i++) {
            UUID id = seedVenue("APPROVED");
            jdbc.update("UPDATE venues SET city=?,name=?,description=? WHERE id=?",
                    city, "Room %02d".formatted(i), "Public listing " + i, id);
        }
        UUID pending = seedVenue("PENDING");
        jdbc.update("UPDATE venues SET city=?,name=?,description=? WHERE id=?", city, "AAA pending", "PRIVATE_PENDING", pending);
        UUID small = seedVenue("APPROVED");
        jdbc.update("UPDATE venues SET city=?,name=?,capacity=10 WHERE id=?", city, "AAA too small", small);
        String filters = "?city=" + city + "&guestCount=60&layout=BANQUET&outsideCateringRequired=true";
        var original = json.readTree(call("GET", "/api/v1/venues/shortlist" + filters, null, null).body());
        assertEquals(5, original.size());
        var response = call("GET", "/api/v1/venues/shortlist/candidates" + filters, null, null);
        assertEquals(200, response.statusCode(), response.body());
        var pool = json.readTree(response.body());
        assertEquals(true, pool.get("truncated").asBoolean());
        assertEquals(90, pool.get("candidates").size());
        assertEquals(original.get(0), pool.get("candidates").get(0).get("match"));
        assertEquals("Loft. Public listing 0", pool.get("candidates").get(0).get("relevanceText").asText());
        assertEquals(true, pool.get("candidates").get(0).get("match").get("needsConfirmation").asBoolean());
        assertEquals("Room 89", pool.get("candidates").get(89).get("match").get("name").asText());
        assertEquals("Room 30", pool.get("candidates").get(30).get("match").get("name").asText());
        assertTrue(!response.body().contains("PRIVATE_PENDING"));
        assertTrue(!response.body().contains("AAA too small"));
        assertTrue(!response.body().contains("ownerProfileId"));
        assertTrue(!response.body().contains("streetAddress"));
        assertTrue(!response.body().contains("pricingUnit"));
        var empty = json.readTree(call("GET", "/api/v1/venues/shortlist/candidates" + filters.replace("guestCount=60","guestCount=100"), null, null).body());
        assertEquals(0, empty.get("candidates").size());
        assertEquals(false, empty.get("truncated").asBoolean());
        assertEquals(400, call("GET", "/api/v1/venues/shortlist/candidates" + filters.replace("guestCount=60", "guestCount=0"), null, null).statusCode());
    }

    @Test
    void candidateEmbeddingIsCurrentApprovedTextOnlyAndInvalidatedOnEdit() throws Exception {
        String city = "Cache" + UUID.randomUUID().toString().substring(0, 8);
        UUID id = seedVenue("APPROVED");
        jdbc.update("UPDATE venues SET city=?,description=? WHERE id=?", city, "Quiet boardroom", id);
        String currentText = "Loft. Quiet boardroom";
        String digest = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(currentText.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        byte[] vector = new byte[384];
        vector[42] = 127;
        jdbc.update("INSERT INTO venue_search_embeddings(venue_id,model_key,text_sha256,vector_i8) VALUES(?,?,?,?)",
                id,"minilm-l6-v2-q8-128-i8-v1",digest,vector);
        String path = "/api/v1/venues/shortlist/candidates?city=" + city + "&guestCount=20";
        var response = json.readTree(call("GET",path,null,null).body()).get("candidates").get(0);
        assertEquals(currentText,response.get("relevanceText").asText());
        var embedding = response.get("embedding");
        assertEquals(digest,embedding.get("textSha256").asText());
        assertEquals("minilm-l6-v2-q8-128-i8-v1",embedding.get("model").asText());
        assertEquals(java.util.Base64.getEncoder().encodeToString(vector),embedding.get("vector").asText());
        assertEquals(200,call("GET",path.replace("/candidates",""),null,null).statusCode());
        assertTrue(!call("GET",path.replace("/candidates",""),null,null).body().contains("embedding"));
        // Exact-text gate independently protects against bad/stale imported rows.
        jdbc.update("UPDATE venue_search_embeddings SET text_sha256=? WHERE venue_id=?", "0".repeat(64),id);
        assertTrue(json.readTree(call("GET",path,null,null).body()).get("candidates").get(0).get("embedding").isNull());
        jdbc.update("UPDATE venue_search_embeddings SET text_sha256=?,vector_i8=? WHERE venue_id=?",digest,new byte[384],id);
        assertTrue(json.readTree(call("GET",path,null,null).body()).get("candidates").get(0).get("embedding").isNull());
        jdbc.update("UPDATE venue_search_embeddings SET vector_i8=? WHERE venue_id=?",vector,id);
        jdbc.update("UPDATE venues SET description=? WHERE id=?","Changed public claim",id);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM venue_search_embeddings WHERE venue_id=?",Integer.class,id));
        var changed = json.readTree(call("GET",path,null,null).body()).get("candidates").get(0);
        assertEquals("Loft. Changed public claim",changed.get("relevanceText").asText());
        assertTrue(changed.get("embedding").isNull());
        jdbc.update("INSERT INTO venue_search_embeddings(venue_id,model_key,text_sha256,vector_i8) VALUES(?,?,?,?)",id,
                "minilm-l6-v2-q8-128-i8-v1",digest,vector);
        jdbc.update("UPDATE venues SET status='PENDING' WHERE id=?",id);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM venue_search_embeddings WHERE venue_id=?",Integer.class,id));
        assertEquals(0,json.readTree(call("GET",path,null,null).body()).get("candidates").size());
    }

    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @Test
    void reviewHandoffRequiresSeparateConsentAndExactSnapshotAndCanBeWithdrawn() throws Exception {
        String path = "/api/v1/enquiry-review";
        String alice = register(UUID.randomUUID()+"@example.test");
        String bob = register(UUID.randomUUID()+"@example.test");
        UUID venue = seedVenue("APPROVED");
        var draft = json.readTree(call("PUT", PATH, alice, draft(venue,60,true,7)).body());
        String key = UUID.randomUUID().toString();
        String payload = """
                {"requestKey":"%s","draftReference":"%s","venueId":"%s","eventDate":"%s",
                 "guestCount":60,"layout":"BANQUET","outsideCateringRequired":true,"agreedToInternalReview":true}
                """.formatted(key,draft.get("reference").asText(),venue,LocalDate.now().plusDays(7));
        assertEquals(401,call("GET",path,null,null).statusCode());
        assertEquals(400,call("POST",path,alice,payload.replace("agreedToInternalReview\":true","agreedToInternalReview\":false")).statusCode());
        assertEquals(409,call("POST",path,bob,payload).statusCode());
        assertEquals(409,call("POST",path,alice,payload.replace("guestCount\":60","guestCount\":61")).statusCode());
        jdbc.update("UPDATE venues SET capacity=59 WHERE id=?",venue);
        assertEquals(409,call("POST",path,alice,payload).statusCode());
        jdbc.update("UPDATE venues SET capacity=80 WHERE id=?",venue);

        // Concurrent duplicate requests must yield one reference and one DB row.
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var one = pool.submit(() -> call("POST",path,alice,payload));
            var two = pool.submit(() -> call("POST",path,alice,payload));
            var first = one.get(); var second = two.get();
            assertEquals(200,first.statusCode(),first.body());
            assertEquals(200,second.statusCode(),second.body());
            assertEquals(first.body(),second.body());
            var review=json.readTree(first.body());
            assertEquals("PENDING_REVIEW",review.get("status").asText());
            assertEquals(false,review.has("customerId"));
            assertEquals(false,review.has("email"));
            assertEquals(false,review.has("phone"));
            String reference=review.get("reference").asText();
            assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM enquiry_review_requests WHERE request_key=?",Integer.class, UUID.fromString(key)));
            assertEquals(409,call("POST",path,alice,payload.replace(key,UUID.randomUUID().toString())).statusCode());
            assertEquals(404,call("GET",path,bob,null).statusCode());
            assertEquals(204,call("DELETE",path+"/"+reference,bob,null).statusCode());
            assertEquals(first.body(),call("GET",path,alice,null).body());
            assertEquals(403,call("GET","/api/v1/admin/enquiry-reviews",alice,null).statusCode());
            String owner = token(call("POST","/api/v1/auth/register",null,
                    "{\"email\":\""+UUID.randomUUID()+"@example.test\",\"password\":\"not-a-real-password-123\",\"displayName\":\"Owner\",\"role\":\"OWNER\",\"businessName\":\"Test owner\"}"),201);
            assertEquals(403,call("GET",path,owner,null).statusCode());
            assertEquals(403,call("GET","/api/v1/admin/enquiry-reviews",owner,null).statusCode());
            String adminEmail=UUID.randomUUID()+"@example.test";
            jdbc.update("INSERT INTO users(id,email,display_name,role,password_hash) VALUES (?,?,?,'ADMIN',?)",
                    UUID.randomUUID(),adminEmail,"Reviewer",passwordEncoder.encode("not-a-real-password-123"));
            String admin=token(call("POST","/api/v1/auth/login",null,
                    "{\"email\":\""+adminEmail+"\",\"password\":\"not-a-real-password-123\"}"),200);
            var queue=call("GET","/api/v1/admin/enquiry-reviews",admin,null);
            assertEquals(200,queue.statusCode(),queue.body());
            assertEquals(true,queue.body().contains(reference));
            assertEquals(false,queue.body().contains("customerId"));
            assertEquals(400,call("GET","/api/v1/admin/enquiry-reviews?size=51",admin,null).statusCode());

            // Editing a private draft never mutates the queued snapshot.
            assertEquals(200,call("PUT",PATH,alice,draft(venue,70,true,7)).statusCode());
            assertEquals(first.body(),call("GET",path,alice,null).body());
            assertEquals(204,call("DELETE",path+"/"+reference,alice,null).statusCode());
            assertEquals(404,call("GET",path,alice,null).statusCode());
            assertEquals(false,call("GET","/api/v1/admin/enquiry-reviews",admin,null).body().contains(reference));
            assertEquals(204,call("DELETE",path+"/"+reference,alice,null).statusCode());
            var withdrawn=json.readTree(call("POST",path,alice,payload).body());
            assertEquals("WITHDRAWN",withdrawn.get("status").asText());
            assertEquals(true,withdrawn.get("venueId").isNull());
            assertEquals(true,withdrawn.get("guestCount").isNull());
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM enquiry_review_requests WHERE reference=? AND event_date IS NOT NULL",Integer.class,UUID.fromString(reference)));
            // A withdrawn key cannot be resurrected; nine additional recent tombstones fill the rolling quota.
            UUID customer=jdbc.queryForObject("SELECT customer_id FROM enquiry_review_requests WHERE reference=?",UUID.class,UUID.fromString(reference));
            for(int n=0;n<9;n++) jdbc.update("""
                    INSERT INTO enquiry_review_requests(reference,customer_id,request_key,status,withdrawn_at)
                    VALUES (?,?,?,'WITHDRAWN',now())
                    """,UUID.randomUUID(),customer,UUID.randomUUID());
            String fresh=payload.replace(key,UUID.randomUUID().toString()).replace("guestCount\":60","guestCount\":70");
            assertEquals(409,call("POST",path,alice,fresh).statusCode());
            jdbc.update("UPDATE enquiry_review_requests SET created_at=now()-interval '25 hours' WHERE reference=?",UUID.fromString(reference));
            assertEquals(200,call("POST",path,alice,fresh).statusCode());
        } finally { pool.shutdownNow(); }
    }

    @Test
    void reviewerDecisionsRequireRoleFreshFactsAndAreWithdrawable() throws Exception {
        String path="/api/v1/enquiry-review", adminPath="/api/v1/admin/enquiry-reviews";
        String customer=register(UUID.randomUUID()+"@example.test");
        String other=register(UUID.randomUUID()+"@example.test");
        String email=UUID.randomUUID()+"@example.test";
        UUID reviewer=UUID.randomUUID();
        jdbc.update("INSERT INTO users(id,email,display_name,role,password_hash) VALUES (?,?,?,'ADMIN',?)",
                reviewer,email,"Reviewer",passwordEncoder.encode("not-a-real-password-123"));
        String admin=token(call("POST","/api/v1/auth/login",null,
                "{\"email\":\""+email+"\",\"password\":\"not-a-real-password-123\"}"),200);
        UUID venue=seedVenue("APPROVED");
        var saved=json.readTree(call("PUT",PATH,customer,draft(venue,60,true,7)).body());
        String key=UUID.randomUUID().toString();
        String payload="""
                {"requestKey":"%s","draftReference":"%s","venueId":"%s","eventDate":"%s",
                 "guestCount":60,"layout":"BANQUET","outsideCateringRequired":true,"agreedToInternalReview":true}
                """.formatted(key,saved.get("reference").asText(),venue,LocalDate.now().plusDays(7));
        var queued=call("POST",path,customer,payload);
        assertEquals(200,queued.statusCode(),queued.body());
        String reference=json.readTree(queued.body()).get("reference").asText();
        String decision=adminPath+"/"+reference+"/decision";
        String checked="{\"outcome\":\"CHECKED\"}", needs="{\"outcome\":\"NEEDS_CONFIRMATION\"}";
        assertEquals(401,call("POST",decision,null,checked).statusCode());
        assertEquals(403,call("POST",decision,customer,checked).statusCode());
        assertEquals(400,call("POST",decision,admin,"{}").statusCode());
        assertEquals(400,call("POST",decision,admin,"{\"outcome\":\"APPROVED\"}").statusCode());
        assertEquals(409,call("POST",decision,admin,checked).statusCode());
        jdbc.update("""
                INSERT INTO venue_fit_facts(venue_id,banquet_capacity,capacity_source_url,outside_catering_policy,
                    catering_source_url,reviewed_on,catering_conditions)
                VALUES (?,65,'https://example.test/seating','ALLOWED','https://example.test/catering',CURRENT_DATE-91,NULL)
                """,venue);
        assertEquals(409,call("POST",decision,admin,checked).statusCode());
        jdbc.update("UPDATE venue_fit_facts SET reviewed_on=CURRENT_DATE, catering_conditions='Insurance required' WHERE venue_id=?",venue);
        assertEquals(409,call("POST",decision,admin,checked).statusCode());
        jdbc.update("UPDATE venue_fit_facts SET catering_conditions=NULL, banquet_capacity=59 WHERE venue_id=?",venue);
        assertEquals(409,call("POST",decision,admin,checked).statusCode());
        jdbc.update("UPDATE venue_fit_facts SET banquet_capacity=65 WHERE venue_id=?",venue);
        jdbc.update("UPDATE venues SET status='PENDING' WHERE id=?",venue);
        assertEquals(409,call("POST",decision,admin,checked).statusCode());
        jdbc.update("UPDATE venues SET status='APPROVED' WHERE id=?",venue);
        var result=call("POST",decision,admin,checked);
        assertEquals(200,result.statusCode(),result.body());
        var body=json.readTree(result.body());
        assertEquals("CHECKED",body.get("status").asText());
        assertEquals(false,body.get("reviewedAt").isNull());
        assertEquals(false,body.has("reviewedBy"));
        assertEquals(false,body.has("customerId"));
        assertEquals(result.body(),call("POST",decision,admin,checked).body());
        assertEquals(409,call("POST",decision,admin,needs).statusCode());
        assertEquals(result.body(),call("GET",path,customer,null).body());
        assertEquals(result.body(),call("POST",path,customer,payload).body());
        assertEquals(409,call("POST",path,customer,payload.replace(key,UUID.randomUUID().toString())).statusCode());
        assertEquals(404,call("GET",path,other,null).statusCode());
        assertEquals(false,call("GET",adminPath,admin,null).body().contains(reference));
        assertEquals(204,call("DELETE",path+"/"+reference,other,null).statusCode());
        assertEquals(result.body(),call("GET",path,customer,null).body());
        assertEquals(204,call("DELETE",path+"/"+reference,customer,null).statusCode());
        assertEquals(409,call("POST",decision,admin,checked).statusCode());
        var erased=json.readTree(call("POST",path,customer,payload).body());
        assertEquals("WITHDRAWN",erased.get("status").asText());
        assertEquals(true,erased.get("reviewedAt").isNull());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM enquiry_review_requests WHERE reference=? AND reviewed_by IS NOT NULL",Integer.class,UUID.fromString(reference)));
        var second=json.readTree(call("POST",path,customer,payload.replace(key,UUID.randomUUID().toString())).body());
        String ref2=second.get("reference").asText();
        var needsResult=call("POST",adminPath+"/"+ref2+"/decision",admin,needs);
        assertEquals(200,needsResult.statusCode(),needsResult.body());
        assertEquals("NEEDS_CONFIRMATION",json.readTree(needsResult.body()).get("status").asText());
        assertEquals(needsResult.body(),call("GET",path,customer,null).body());
        assertEquals(204,call("DELETE",path+"/"+ref2,customer,null).statusCode());
    }

    @Test
    void ownerSharingRequiresVerifiedAssociationSeparateConsentFreshFitAndRevocation() throws Exception {
        String customer=register(UUID.randomUUID()+"@example.test"), other=register(UUID.randomUUID()+"@example.test");
        String email=UUID.randomUUID()+"@example.test";
        jdbc.update("INSERT INTO users(id,email,display_name,role,password_hash) VALUES (?,?,?,'ADMIN',?)",
                UUID.randomUUID(),email,"Reviewer",passwordEncoder.encode("not-a-real-password-123"));
        String admin=token(call("POST","/api/v1/auth/login",null,
                "{\"email\":\""+email+"\",\"password\":\"not-a-real-password-123\"}"),200);
        UUID venue=seedVenue("APPROVED"), wrongVenue=seedVenue("APPROVED");
        UUID profile=jdbc.queryForObject("SELECT owner_profile_id FROM venues WHERE id=?",UUID.class,venue);
        UUID wrongProfile=jdbc.queryForObject("SELECT owner_profile_id FROM venues WHERE id=?",UUID.class,wrongVenue);
        String ownerEmail=jdbc.queryForObject("SELECT u.email FROM users u JOIN venue_owner_profiles p ON p.user_id=u.id WHERE p.id=?",String.class,profile);
        String otherEmail=jdbc.queryForObject("SELECT u.email FROM users u JOIN venue_owner_profiles p ON p.user_id=u.id WHERE p.id=?",String.class,wrongProfile);
        jdbc.update("UPDATE users SET password_hash=? WHERE email IN (?,?)",passwordEncoder.encode("not-a-real-password-123"),ownerEmail,otherEmail);
        String owner=token(call("POST","/api/v1/auth/login",null,"{\"email\":\""+ownerEmail+"\",\"password\":\"not-a-real-password-123\"}"),200);
        String unrelated=token(call("POST","/api/v1/auth/login",null,"{\"email\":\""+otherEmail+"\",\"password\":\"not-a-real-password-123\"}"),200);
        jdbc.update("""
                INSERT INTO venue_fit_facts(venue_id,banquet_capacity,capacity_source_url,outside_catering_policy,catering_source_url,reviewed_on)
                VALUES (?,65,'https://example.test/seating','ALLOWED','https://example.test/catering',CURRENT_DATE)
                """,venue);
        var saved=json.readTree(call("PUT",PATH,customer,draft(venue,60,true,7)).body());
        String path="/api/v1/enquiry-review";
        String payload="""
                {"requestKey":"%s","draftReference":"%s","venueId":"%s","eventDate":"%s",
                 "guestCount":60,"layout":"BANQUET","outsideCateringRequired":true,"agreedToInternalReview":true}
                """.formatted(UUID.randomUUID(),saved.get("reference").asText(),venue,LocalDate.now().plusDays(7));
        var queued=call("POST",path,customer,payload);
        assertEquals(200,queued.statusCode(),queued.body());
        String ref=json.readTree(queued.body()).get("reference").asText(), share=path+"/"+ref+"/owner-sharing";
        String verify="/api/v1/admin/venues/"+venue+"/enquiry-owner-verification", list="/api/v1/owner/enquiry-reviews";
        String verification="{\"expectedOwnerProfileId\":\""+profile+"\",\"independentlyVerified\":true}";
        assertEquals(401,call("GET",list,null,null).statusCode());
        assertEquals(403,call("GET",list,customer,null).statusCode());
        assertEquals(403,call("PUT",verify,owner,verification).statusCode());
        assertEquals(400,call("PUT",verify,admin,verification.replace("true","false")).statusCode());
        assertEquals(409,call("PUT",verify,admin,verification.replace(profile.toString(),wrongProfile.toString())).statusCode());
        assertEquals(204,call("PUT",verify,admin,verification).statusCode());
        assertEquals(404,call("GET",share,customer,null).statusCode());
        assertEquals(200,call("POST","/api/v1/admin/enquiry-reviews/"+ref+"/decision",admin,"{\"outcome\":\"CHECKED\"}").statusCode());
        assertEquals(404,call("GET",share,other,null).statusCode());
        var recipient=call("GET",share,customer,null);
        assertEquals(200,recipient.statusCode(),recipient.body());
        String id=json.readTree(recipient.body()).get("verificationId").asText();
        String consent="{\"verificationId\":\""+id+"\",\"agreedToOwnerReview\":true}";
        assertEquals("[]",call("GET",list,owner,null).body());
        assertEquals(400,call("PUT",share,customer,consent.replace("true","false")).statusCode());
        assertEquals(409,call("PUT",share,other,consent).statusCode());
        var granted=call("PUT",share,customer,consent);
        assertEquals(200,granted.statusCode(),granted.body());
        assertEquals(granted.body(),call("PUT",share,customer,consent).body());
        var events=json.readTree(call("GET",list,owner,null).body());
        assertEquals(1,events.size()); assertEquals(ref,events.get(0).get("reference").asText());
        assertEquals(6,events.get(0).size()); assertEquals(false,events.get(0).has("draftReference")); assertEquals(false,events.get(0).has("confirmationNeeds"));
        assertEquals("[]",call("GET",list,unrelated,null).body());
        assertEquals(400,call("GET",list+"?size=51",owner,null).statusCode());
        jdbc.update("UPDATE venue_fit_facts SET reviewed_on=CURRENT_DATE-91 WHERE venue_id=?",venue);
        assertEquals("[]",call("GET",list,owner,null).body());
        assertEquals(409,call("PUT",share,customer,consent).statusCode());
        jdbc.update("UPDATE venue_fit_facts SET reviewed_on=CURRENT_DATE WHERE venue_id=?",venue);
        assertEquals(204,call("DELETE",share,other,null).statusCode());
        assertEquals(1,json.readTree(call("GET",list,owner,null).body()).size());
        assertEquals(204,call("DELETE",share,customer,null).statusCode());
        assertEquals("[]",call("GET",list,owner,null).body());
        assertEquals(200,call("PUT",share,customer,consent).statusCode());
        assertEquals(204,call("DELETE",verify,admin,null).statusCode());
        assertEquals("[]",call("GET",list,owner,null).body());
        assertEquals(204,call("PUT",verify,admin,verification).statusCode());
        assertEquals(409,call("PUT",share,customer,consent).statusCode());
        assertEquals("[]",call("GET",list,owner,null).body());
        String newId=json.readTree(call("GET",share,customer,null).body()).get("verificationId").asText();
        assertNotEquals(id,newId);
        assertEquals(200,call("PUT",share,customer,consent.replace(id,newId)).statusCode());
        assertEquals(204,call("DELETE",path+"/"+ref,customer,null).statusCode());
        assertEquals("[]",call("GET",list,owner,null).body());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM enquiry_owner_shares WHERE review_reference=?",Integer.class,UUID.fromString(ref)));
    }

    @Autowired com.venuelookup.enquiries.service.EnquiryRetentionService retention;

    @Test
    void accountDeletionRequiresPasswordAndExactConsentAndErasesOnlyCaller() throws Exception {
        String email=UUID.randomUUID()+"@example.test", otherEmail=UUID.randomUUID()+"@example.test";
        String customer=register(email), other=register(otherEmail);
        UUID venue=seedVenue("APPROVED");
        String path="/api/v1/auth/me/delete";
        String confirm="{\"password\":\"not-a-real-password-123\",\"confirmPermanentDeletion\":true}";
        assertEquals(401,call("POST",path,null,confirm).statusCode());
        assertEquals(400,call("POST",path,customer,confirm.replace("true","false")).statusCode());
        assertEquals(401,call("POST",path,customer,confirm.replace("not-a-real-password-123","wrong-password")).statusCode());
        var saved=call("PUT",PATH,customer,draft(venue,60,true,7));
        assertEquals(200,saved.statusCode(),saved.body());
        assertEquals(200,call("PUT",PATH,other,draft(venue,60,true,7)).statusCode());
        UUID customerId=jdbc.queryForObject("SELECT id FROM users WHERE email=?",UUID.class,email);
        UUID otherId=jdbc.queryForObject("SELECT id FROM users WHERE email=?",UUID.class,otherEmail);
        var data=json.readTree(saved.body());
        String ref=createReview(customer,data,venue);
        UUID verification=seedShare(venue,UUID.fromString(ref));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM enquiry_owner_shares WHERE verification_id=?",Integer.class,verification));
        // Existing legacy reservations cannot silently disappear during account deletion.
        UUID booking=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO booking_requests(id,venue_id,customer_user_id,event_type,booking_date,start_time,end_time,guest_count,estimated_total,reference)
            VALUES (?,?,?,'Birthday',CURRENT_DATE+7,'10:00','12:00',20,100,?)
            """,booking,venue,customerId,"VL-"+booking.toString().substring(0,8));
        assertEquals(409,call("POST",path,customer,confirm).statusCode());
        assertEquals(200,call("GET",PATH,customer,null).statusCode());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM enquiry_owner_shares WHERE verification_id=?",Integer.class,verification));
        jdbc.update("DELETE FROM booking_requests WHERE id=?",booking);
        assertEquals(204,call("POST",path,customer,confirm).statusCode());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM users WHERE id=?",Integer.class,customerId));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM enquiry_drafts WHERE customer_id=?",Integer.class,customerId));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM enquiry_review_requests WHERE customer_id=?",Integer.class,customerId));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM enquiry_owner_shares WHERE verification_id=?",Integer.class,verification));
        assertEquals(401,call("GET",PATH,customer,null).statusCode());
        assertEquals(401,call("GET","/api/v1/auth/me",customer,null).statusCode());
        assertEquals(401,call("POST","/api/v1/auth/login",null,"{\"email\":\""+email+"\",\"password\":\"not-a-real-password-123\"}").statusCode());
        assertEquals(200,call("GET",PATH,other,null).statusCode());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM users WHERE id=?",Integer.class,otherId));
        jdbc.update("UPDATE users SET role='OWNER' WHERE id=?",otherId);
        assertEquals(401,call("GET",PATH,other,null).statusCode());
    }

    @Test
    void retentionRemovesExpiredDraftsReviewsAndGrantsButKeepsRecentAndRetryTombstones() throws Exception {
        UUID venue=seedVenue("APPROVED");
        String expired=register(UUID.randomUUID()+"@example.test"), fresh=register(UUID.randomUUID()+"@example.test");
        String tomb=register(UUID.randomUUID()+"@example.test"), oldTomb=register(UUID.randomUUID()+"@example.test");
        var expiredDraft=json.readTree(call("PUT",PATH,expired,draft(venue,60,true,7)).body());
        var freshDraft=json.readTree(call("PUT",PATH,fresh,draft(venue,60,true,7)).body());
        var tombDraft=json.readTree(call("PUT",PATH,tomb,draft(venue,60,true,7)).body());
        var oldTombDraft=json.readTree(call("PUT",PATH,oldTomb,draft(venue,60,true,7)).body());
        UUID expiredRef=UUID.fromString(createReview(expired,expiredDraft,venue));
        UUID freshRef=UUID.fromString(createReview(fresh,freshDraft,venue));
        UUID tombRef=UUID.fromString(createReview(tomb,tombDraft,venue));
        UUID oldTombRef=UUID.fromString(createReview(oldTomb,oldTombDraft,venue));
        UUID verification=seedShare(venue,expiredRef);
        jdbc.update("UPDATE enquiry_drafts SET updated_at=now()-interval '91 days' WHERE reference=?",UUID.fromString(expiredDraft.get("reference").asText()));
        jdbc.update("UPDATE enquiry_review_requests SET created_at=now()-interval '91 days' WHERE reference=?",expiredRef);
        assertEquals(204,call("DELETE","/api/v1/enquiry-review/"+tombRef,tomb,null).statusCode());
        assertEquals(204,call("DELETE","/api/v1/enquiry-review/"+oldTombRef,oldTomb,null).statusCode());
        jdbc.update("UPDATE enquiry_review_requests SET withdrawn_at=now()-interval '8 days' WHERE reference=?",oldTombRef);
        retention.purge();
        retention.purge(); // idempotent repeat
        assertEquals(404,call("GET",PATH,expired,null).statusCode());
        assertEquals(404,call("GET","/api/v1/enquiry-review",expired,null).statusCode());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM enquiry_owner_shares WHERE verification_id=?",Integer.class,verification));
        assertEquals(200,call("GET",PATH,fresh,null).statusCode());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM enquiry_review_requests WHERE reference=?",Integer.class,freshRef));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM enquiry_review_requests WHERE reference=?",Integer.class,tombRef));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM enquiry_review_requests WHERE reference=?",Integer.class,oldTombRef));
        assertEquals(200,call("GET","/api/v1/auth/me",expired,null).statusCode());
    }

    @Test
    void reviewedFactsRequireExactVerifiedMappingAndRevisionAndExpireWithoutFalseExclusion() throws Exception {
        String adminEmail=UUID.randomUUID()+"@example.test";
        UUID adminId=UUID.randomUUID();
        jdbc.update("INSERT INTO users(id,email,display_name,role,password_hash) VALUES (?,?,?,'ADMIN',?)",
                adminId,adminEmail,"Reviewer",passwordEncoder.encode("not-a-real-password-123"));
        String admin=token(call("POST","/api/v1/auth/login",null,
                "{\"email\":\""+adminEmail+"\",\"password\":\"not-a-real-password-123\"}"),200);
        String customer=register(UUID.randomUUID()+"@example.test");
        UUID venue=seedVenue("APPROVED"), pending=seedVenue("PENDING");
        String city="ReviewedRoom"+UUID.randomUUID().toString().substring(0,8);
        jdbc.update("UPDATE venues SET city=? WHERE id=?",city,venue);
        UUID owner=jdbc.queryForObject("SELECT owner_profile_id FROM venues WHERE id=?",UUID.class,venue);
        LocalDate today=jdbc.queryForObject("SELECT CURRENT_DATE",LocalDate.class);
        String base="/api/v1/admin/venues/"+venue+"/fit-facts";
        String publicFacts="/api/v1/venues/"+venue+"/fit-facts";
        String verify="/api/v1/admin/venues/"+venue+"/enquiry-owner-verification";
        String verification="{\"expectedOwnerProfileId\":\""+owner+"\",\"independentlyVerified\":true}";
        assertEquals(401,call("GET",base,null,null).statusCode());
        assertEquals(403,call("GET",base,customer,null).statusCode());
        assertEquals(409,call("GET","/api/v1/admin/venues/"+pending+"/fit-facts",admin,null).statusCode());
        var before=json.readTree(call("GET",base,admin,null).body());
        String facts="""
            {"banquetCapacity":65,"standingCapacity":null,"capacitySourceUrl":"https://example.test/room",
             "outsideCateringPolicy":"ALLOWED","cateringSourceUrl":"https://example.test/policy",
             "cateringConditions":null,"reviewedOn":"%s"}
            """.formatted(today);
        assertEquals(409,call("PUT",base,admin,reviewedUpdate(before,facts,false)).statusCode());
        assertEquals(204,call("PUT",verify,admin,verification).statusCode());
        var current=json.readTree(call("GET",base,admin,null).body());
        String payload=reviewedUpdate(current,facts,false);
        assertEquals(403,call("PUT",base,customer,payload).statusCode());
        assertEquals(409,call("PUT",base,admin,payload.replace(owner.toString(),UUID.randomUUID().toString())).statusCode());
        var invalidSource=call("PUT",base,admin,payload.replace("https://example.test/room","https://secret@example.test/room"));
        assertEquals(400,invalidSource.statusCode(),invalidSource.body());
        assertEquals(400,call("PUT",base,admin,payload.replace("\"reviewedOn\":\""+today+"\"","\"reviewedOn\":\""+today.minusDays(91)+"\"")).statusCode());
        assertEquals(400,call("PUT",base,admin,payload.replace("\"banquetCapacity\":65","\"banquetCapacity\":99")).statusCode());
        var published=call("PUT",base,admin,payload);
        assertEquals(200,published.statusCode(),published.body());
        var updated=json.readTree(published.body());
        assertEquals(65,json.readTree(call("GET",publicFacts,null,null).body()).get("banquetCapacity").asInt());
        assertEquals(adminId,jdbc.queryForObject("SELECT recorded_by FROM venue_fit_facts WHERE venue_id=?",UUID.class,venue));
        assertEquals(409,call("PUT",base,admin,payload).statusCode());
        String search="/api/v1/venues/shortlist?city="+city+"&layout=BANQUET&outsideCateringRequired=true&guestCount=70";
        assertEquals(0,json.readTree(call("GET",search,null,null).body()).size());
        assertEquals(422,call("PUT",PATH,customer,draft(venue,70,true,7)).statusCode());
        // Expired evidence is hidden and cannot cause a false exclusion.
        jdbc.update("UPDATE venue_fit_facts SET reviewed_on=CURRENT_DATE-91 WHERE venue_id=?",venue);
        assertEquals(404,call("GET",publicFacts,null,null).statusCode());
        var expired=json.readTree(call("GET",search,null,null).body());
        assertEquals(1,expired.size());
        assertEquals(true,expired.get(0).get("needsConfirmation").asBoolean());
        assertEquals(true,expired.get(0).get("facts").isNull());
        assertEquals(200,call("PUT",PATH,customer,draft(venue,70,true,7)).statusCode());
        // Fresh facts can be restored following a fresh inspection, with a new revision.
        var stale=json.readTree(call("GET",base,admin,null).body());
        var refreshed=call("PUT",base,admin,reviewedUpdate(stale,facts,false));
        assertEquals(200,refreshed.statusCode(),refreshed.body());
        var fresh=json.readTree(refreshed.body());
        assertNotEquals(updated.get("revision"),fresh.get("revision"));
        var saved=json.readTree(call("PUT",PATH,customer,draft(venue,60,true,7)).body());
        String ref=createReview(customer,saved,venue);
        assertEquals(200,call("POST","/api/v1/admin/enquiry-reviews/"+ref+"/decision",admin,"{\"outcome\":\"CHECKED\"}").statusCode());
        String recipient=fresh.get("listing").get("verifiedRecipientId").asText();
        String share="/api/v1/enquiry-review/"+ref+"/owner-sharing";
        assertEquals(200,call("PUT",share,customer,"{\"verificationId\":\""+recipient+"\",\"agreedToOwnerReview\":true}").statusCode());
        // Two concurrent updates from the same inspected revision cannot both succeed.
        var x=java.util.concurrent.CompletableFuture.supplyAsync(()->{
            try{return call("PUT",base,admin,reviewedUpdate(fresh,facts.replace("65","66"),false)).statusCode();}
            catch(Exception e){throw new RuntimeException(e);}
        });
        var y=java.util.concurrent.CompletableFuture.supplyAsync(()->{
            try{return call("PUT",base,admin,reviewedUpdate(fresh,facts.replace("65","67"),false)).statusCode();}
            catch(Exception e){throw new RuntimeException(e);}
        });
        assertEquals(java.util.Set.of(200,409),java.util.Set.of(x.get(),y.get()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM enquiry_owner_shares WHERE verification_id=?",Integer.class,UUID.fromString(recipient)));
        var latest=json.readTree(call("GET",base,admin,null).body());
        assertEquals(200,call("PUT",base,admin,reviewedUpdate(latest,"null",true)).statusCode());
        assertEquals(404,call("GET",publicFacts,null,null).statusCode());
        var withdrawn=json.readTree(call("GET",base,admin,null).body());
        assertEquals(200,call("PUT",base,admin,reviewedUpdate(withdrawn,facts,false)).statusCode());
        // Renaming a room or moving it cannot revive the old room evidence or consent.
        jdbc.update("UPDATE venues SET street_address='Changed room address' WHERE id=?",venue);
        assertEquals(404,call("GET",publicFacts,null,null).statusCode());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM enquiry_owner_verifications WHERE venue_id=?",Integer.class,venue));
        assertEquals(409,call("PUT",base,admin,reviewedUpdate(withdrawn,facts,false)).statusCode());
    }

    @Test
    void reviewedUsdFloorOnlyExcludesKnownOverBudgetAndRevokesOnEvidenceChanges() throws Exception {
        String email=UUID.randomUUID()+"@example.test";
        UUID adminId=UUID.randomUUID();
        jdbc.update("INSERT INTO users(id,email,display_name,role,password_hash) VALUES (?,?,?,'ADMIN',?)",
                adminId,email,"Budget reviewer",passwordEncoder.encode("not-a-real-password-123"));
        String admin=token(call("POST","/api/v1/auth/login",null,
                "{\"email\":\""+email+"\",\"password\":\"not-a-real-password-123\"}"),200);
        String customer=register(UUID.randomUUID()+"@example.test");
        UUID venue=seedVenue("APPROVED"), unknown=seedVenue("APPROVED"), pending=seedVenue("PENDING");
        String city="Budget"+UUID.randomUUID().toString().substring(0,8);
        for(UUID id:new UUID[]{venue,unknown,pending}) jdbc.update("UPDATE venues SET city=?,state_code='FL',country_code='US' WHERE id=?",city,id);
        var owner=jdbc.queryForObject("SELECT owner_profile_id FROM venues WHERE id=?",UUID.class,venue);
        LocalDate today=jdbc.queryForObject("SELECT CURRENT_DATE",LocalDate.class);
        String base="/api/v1/admin/venues/"+venue+"/budget-floor";
        String verify="/api/v1/admin/venues/"+venue+"/enquiry-owner-verification";
        String verification="{\"expectedOwnerProfileId\":\""+owner+"\",\"independentlyVerified\":true}";
        String floor="""
            {"minimumTotalUsdCents":50000,"currency":"USD","sourceUrl":"https://example.test/room-guide","reviewedOn":"%s"}
            """.formatted(today);
        assertEquals(401,call("GET",base,null,null).statusCode());
        assertEquals(403,call("GET",base,customer,null).statusCode());
        assertEquals(409,call("GET","/api/v1/admin/venues/"+pending+"/budget-floor",admin,null).statusCode());
        var before=json.readTree(call("GET",base,admin,null).body());
        assertEquals(409,call("PUT",base,admin,budgetUpdate(before,floor,false)).statusCode());
        assertEquals(204,call("PUT",verify,admin,verification).statusCode());
        var current=json.readTree(call("GET",base,admin,null).body());
        String payload=budgetUpdate(current,floor,false);
        assertEquals(403,call("PUT",base,customer,payload).statusCode());
        assertEquals(400,call("PUT",base,admin,payload.replace("\"minimumTotalUsdCents\":50000","\"minimumTotalUsdCents\":0")).statusCode());
        assertEquals(400,call("PUT",base,admin,payload.replace("room-guide","room-guide?token=secret")).statusCode());
        assertEquals(400,call("PUT",base,admin,payload.replace("\"currency\":\"USD\"","\"currency\":\"INR\"")).statusCode());
        assertEquals(400,call("PUT",base,admin,payload.replace("\"minimumTotalUsdCents\":50000","\"minimumTotalUsdCents\":50000.5")).statusCode());
        assertEquals(400,call("PUT",base,admin,payload.replace("\"reviewedOn\":\""+today+"\"","\"reviewedOn\":\""+today.minusDays(91)+"\"")).statusCode());
        assertEquals(400,call("PUT",base,admin,payload.replace("\"reviewedOn\":\""+today+"\"","\"reviewedOn\":\""+today.plusDays(1)+"\"")).statusCode());
        assertEquals(400,call("PUT",base,admin,payload.replace("\"independentlyReviewed\":true","\"independentlyReviewed\":false")).statusCode());
        assertEquals(409,call("PUT",base,admin,payload.replace(owner.toString(),UUID.randomUUID().toString())).statusCode());
        var published=call("PUT",base,admin,payload);
        assertEquals(200,published.statusCode(),published.body());
        assertEquals(409,call("PUT",base,admin,payload).statusCode());
        assertEquals(adminId,jdbc.queryForObject("SELECT recorded_by FROM venue_usd_budget_floors WHERE venue_id=?",UUID.class,venue));
        String path="/api/v1/venues/shortlist?city="+city+"&state=FL&guestCount=20";
        var below=json.readTree(call("GET",path+"&budgetUsdCents=49999",null,null).body());
        assertEquals(1,below.size());assertEquals(unknown.toString(),below.get(0).get("venueId").asText());
        assertEquals(49999,below.get(0).get("budgetLimitUsdCents").asInt());assertTrue(below.get(0).get("budgetFloor").isNull());
        var at=json.readTree(call("GET",path+"&budgetUsdCents=50000",null,null).body());
        assertEquals(2,at.size());assertTrue(at.toString().contains("minimumTotalUsdCents"));
        assertTrue(at.toString().contains("https://example.test/room-guide"));
        assertTrue(!at.toString().contains("recordedBy") && !at.toString().contains("verificationId") && !at.toString().contains("ownerProfileId"));
        var pool=json.readTree(call("GET",path.replace("shortlist?","shortlist/candidates?")+"&budgetUsdCents=49999",null,null).body());
        assertEquals(1,pool.get("candidates").size());assertEquals(unknown.toString(),pool.get("candidates").get(0).get("match").get("venueId").asText());
        assertEquals(400,call("GET",path+"&budgetInr=50000",null,null).statusCode());
        assertEquals(400,call("GET",path+"&budgetUsdCents=0",null,null).statusCode());
        assertEquals(400,call("GET",path+"&budgetUsdCents=1000000001",null,null).statusCode());
        assertEquals(400,call("GET",path+"&budgetUsdCents=1.5",null,null).statusCode());
        // A stale floor cannot exclude the venue, nor can a legacy USD/hour price.
        jdbc.update("UPDATE venue_usd_budget_floors SET reviewed_on=CURRENT_DATE-91 WHERE venue_id=?",venue);
        var expired=json.readTree(call("GET",path+"&budgetUsdCents=1",null,null).body());
        assertEquals(2,expired.size());assertTrue(expired.get(0).get("budgetFloor").isNull()&&expired.get(1).get("budgetFloor").isNull());
        var stale=json.readTree(call("GET",base,admin,null).body());
        assertEquals(200,call("PUT",base,admin,budgetUpdate(stale,floor,false)).statusCode());
        // Owner edits invalidate evidence; a fresh inspection and review are required.
        jdbc.update("UPDATE venues SET price=price+1 WHERE id=?",venue);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM venue_usd_budget_floors WHERE venue_id=?",Integer.class,venue));
        var edited=json.readTree(call("GET",base,admin,null).body());
        assertEquals(200,call("PUT",base,admin,budgetUpdate(edited,floor,false)).statusCode());
        var fresh=json.readTree(call("GET",base,admin,null).body());
        var x=java.util.concurrent.CompletableFuture.supplyAsync(()->{
            try{return call("PUT",base,admin,budgetUpdate(fresh,floor.replace("50000","60000"),false)).statusCode();}
            catch(Exception e){throw new RuntimeException(e);}
        });
        var y=java.util.concurrent.CompletableFuture.supplyAsync(()->{
            try{return call("PUT",base,admin,budgetUpdate(fresh,floor.replace("50000","70000"),false)).statusCode();}
            catch(Exception e){throw new RuntimeException(e);}
        });
        assertEquals(java.util.Set.of(200,409),java.util.Set.of(x.get(),y.get()));
        var latest=json.readTree(call("GET",base,admin,null).body());
        assertEquals(200,call("PUT",base,admin,budgetUpdate(latest,"null",true)).statusCode());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM venue_usd_budget_floors WHERE venue_id=?",Integer.class,venue));
        var removed=json.readTree(call("GET",base,admin,null).body());
        assertEquals(200,call("PUT",base,admin,budgetUpdate(removed,floor,false)).statusCode());
        assertEquals(204,call("DELETE",verify,admin,null).statusCode());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM venue_usd_budget_floors WHERE venue_id=?",Integer.class,venue));
        assertEquals(2,json.readTree(call("GET",path+"&budgetUsdCents=1",null,null).body()).size());
    }

    @Test
    void explicitUsStateScopeExcludesLegacyAndOtherStates() throws Exception {
        UUID florida=seedVenue("APPROVED"), anotherCity=seedVenue("APPROVED"),
            otherState=seedVenue("APPROVED"), legacy=seedVenue("APPROVED"), pending=seedVenue("PENDING");
        String city="Springfield"+UUID.randomUUID().toString().substring(0,8);
        jdbc.update("UPDATE venues SET city=?,state_code='FL',country_code='US' WHERE id=?",city,florida);
        jdbc.update("UPDATE venues SET city='SyntheticMiami',state_code='FL',country_code='US' WHERE id=?",anotherCity);
        jdbc.update("UPDATE venues SET city=?,state_code='MA',country_code='US' WHERE id=?",city,otherState);
        jdbc.update("UPDATE venues SET city=?,state_code='FL' WHERE id=?",city,legacy);
        jdbc.update("UPDATE venues SET city=?,state_code='FL',country_code='US' WHERE id=?",city,pending);
        String query="/api/v1/venues/shortlist?city="+city+"&guestCount=15";
        var fl=json.readTree(call("GET",query+"&state=FL",null,null).body());
        assertEquals(1,fl.size());assertEquals(florida.toString(),fl.get(0).get("venueId").asText());
        assertEquals("US",fl.get(0).get("country").asText());assertEquals("FL",fl.get(0).get("state").asText());
        var ma=json.readTree(call("GET",query+"&state=MA",null,null).body());
        assertEquals(1,ma.size());assertEquals(otherState.toString(),ma.get(0).get("venueId").asText());
        var statewide=json.readTree(call("GET","/api/v1/venues/shortlist/candidates?state=FL&guestCount=15",null,null).body()).get("candidates");
        assertTrue(statewide.toString().contains(florida.toString())&&statewide.toString().contains(anotherCity.toString()));
        assertTrue(!statewide.toString().contains(legacy.toString())&&!statewide.toString().contains(otherState.toString())&&!statewide.toString().contains(pending.toString()));
        assertEquals(400,call("GET",query+"&state=TG",null,null).statusCode());
        assertEquals(400,call("GET",query+"&budgetUsdCents=50000",null,null).statusCode());
        assertEquals(404,call("GET","/api/v1/venues/"+legacy+"?country=US",null,null).statusCode());
        var browse=json.readTree(call("GET","/api/v1/venues?country=US&city="+city,null,null).body()).get("content");
        assertEquals(2,browse.size());assertTrue(!browse.toString().contains(legacy.toString()));
        assertEquals(200,call("GET","/api/v1/venues/"+florida+"?country=US",null,null).statusCode());
    }

    @Test
    void ownerCanEditListingWithoutDuplicatingUnchangedAmenities() throws Exception {
        UUID existing=seedVenue("PENDING");
        String email=jdbc.queryForObject("SELECT u.email FROM users u JOIN venue_owner_profiles p ON p.user_id=u.id JOIN venues v ON v.owner_profile_id=p.id WHERE v.id=?",String.class,existing);
        jdbc.update("UPDATE users SET password_hash=? WHERE email=?",passwordEncoder.encode("not-a-real-password-123"),email);
        String owner=token(call("POST","/api/v1/auth/login",null,
                "{\"email\":\""+email+"\",\"password\":\"not-a-real-password-123\"}"),200);
        String payload="""
            {"name":"US test room","type":"Loft","address":"42 Test Ave","city":"Austin","state":"TX",
             "country":"US","description":"Synthetic room","pricing":"HOUR","price":125.50,"discount":0,
             "capacity":30,"indoor":true,"eventTypes":["Workshop"],"amenities":["Wi-Fi"]}
            """;
        var created=call("POST","/api/v1/owner/venues",owner,payload);
        assertEquals(201,created.statusCode(),created.body());
        String id=json.readTree(created.body()).get("venue").get("id").asText();
        var edited=call("PUT","/api/v1/owner/venues/"+id,owner,payload.replace("\"capacity\":30","\"capacity\":42"));
        assertEquals(200,edited.statusCode(),edited.body());
        assertEquals(42,json.readTree(edited.body()).get("venue").get("capacity").asInt());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM venue_amenities WHERE venue_id=?",Integer.class,UUID.fromString(id)));
        jdbc.update("UPDATE venues SET status='APPROVED' WHERE id=?",UUID.fromString(id));
        var changed=call("PUT","/api/v1/owner/venues/"+id,owner,payload.replace("Wi-Fi","Parking"));
        assertEquals(200,changed.statusCode(),changed.body());
        assertEquals("PENDING",json.readTree(changed.body()).get("status").asText());
        assertEquals(404,call("GET","/api/v1/venues/"+id+"?country=US",null,null).statusCode());
        assertEquals("Parking",jdbc.queryForObject("SELECT amenity_name FROM venue_amenities WHERE venue_id=?",String.class,UUID.fromString(id)));
    }

    @Test
    void checkedModerationAndRecipientRejectStaleSnapshots() throws Exception {
        UUID venue=seedVenue("PENDING");
        jdbc.update("UPDATE venues SET country_code='US' WHERE id=?",venue);
        String email=jdbc.queryForObject("SELECT u.email FROM users u JOIN venue_owner_profiles p ON p.user_id=u.id JOIN venues v ON v.owner_profile_id=p.id WHERE v.id=?",String.class,venue);
        jdbc.update("UPDATE users SET password_hash=? WHERE email=?",passwordEncoder.encode("not-a-real-password-123"),email);
        String owner=token(call("POST","/api/v1/auth/login",null,
                "{\"email\":\""+email+"\",\"password\":\"not-a-real-password-123\"}"),200);
        UUID adminId=UUID.randomUUID();String adminEmail=adminId+"@example.test";
        jdbc.update("INSERT INTO users(id,email,display_name,role,password_hash) VALUES (?,?,?,'ADMIN',?)",adminId,adminEmail,"Test reviewer",passwordEncoder.encode("not-a-real-password-123"));
        String admin=token(call("POST","/api/v1/auth/login",null,
                "{\"email\":\""+adminEmail+"\",\"password\":\"not-a-real-password-123\"}"),200);
        String base="/api/v1/admin/venues/"+venue;
        assertEquals(403,call("GET",base+"/moderation",owner,null).statusCode());
        var first=call("GET",base+"/moderation",admin,null);assertEquals(200,first.statusCode(),first.body());
        var firstRevision=json.readTree(first.body()).get("revision").asText();
        jdbc.update("INSERT INTO venue_amenities(id,venue_id,amenity_name) VALUES (?,?,?)",UUID.randomUUID(),venue,"Wi-Fi");
        String stale="{\"expectedRevision\":\""+firstRevision+"\",\"outcome\":\"APPROVE\",\"reason\":null,\"independentlyReviewed\":true}";
        assertEquals(409,call("POST",base+"/moderation",admin,stale).statusCode());
        var latest=call("GET",base+"/moderation",admin,null);assertEquals(200,latest.statusCode(),latest.body());
        String checked=stale.replace(firstRevision,json.readTree(latest.body()).get("revision").asText());
        assertEquals(400,call("POST",base+"/moderation",admin,checked.replace("true","false")).statusCode());
        var approved=call("POST",base+"/moderation",admin,checked);assertEquals(200,approved.statusCode(),approved.body());
        var reviewed=json.readTree(call("GET",base+"/fit-facts",admin,null).body());
        String recipient="{\"expectedListing\":"+reviewed.get("listing")+",\"independentlyReviewed\":true,\"revoke\":false}";
        assertEquals(403,call("PUT",base+"/fit-facts/recipient",owner,recipient).statusCode());
        var verified=call("PUT",base+"/fit-facts/recipient",admin,recipient);assertEquals(200,verified.statusCode(),verified.body());
        assertEquals(409,call("PUT",base+"/fit-facts/recipient",admin,recipient).statusCode());
        String revoke="{\"expectedListing\":"+json.readTree(verified.body()).get("listing")+",\"independentlyReviewed\":true,\"revoke\":true}";
        var revoked=call("PUT",base+"/fit-facts/recipient",admin,revoke);assertEquals(200,revoked.statusCode(),revoked.body());
        assertTrue(json.readTree(revoked.body()).get("listing").get("verifiedRecipientId").isNull());
    }

    private String budgetUpdate(tools.jackson.databind.JsonNode snapshot,String floor,boolean withdraw) {
        return """
            {"expectedListing":%s,"expectedRevision":%s,"independentlyReviewed":true,"withdraw":%s,"floor":%s}
            """.formatted(snapshot.get("listing"),snapshot.get("revision"),withdraw,floor);
    }

    private String reviewedUpdate(tools.jackson.databind.JsonNode snapshot,String facts,boolean withdraw) {
        return """
            {"expectedListing":%s,"expectedRevision":%s,"independentlyReviewed":true,"withdraw":%s,"facts":%s}
            """.formatted(snapshot.get("listing"),snapshot.get("revision"),withdraw,facts);
    }

    private String createReview(String token,tools.jackson.databind.JsonNode draft,UUID venue) throws Exception {
        var queued=call("POST","/api/v1/enquiry-review",token,"""
                {"requestKey":"%s","draftReference":"%s","venueId":"%s","eventDate":"%s",
                 "guestCount":60,"layout":"BANQUET","outsideCateringRequired":true,"agreedToInternalReview":true}
                """.formatted(UUID.randomUUID(),draft.get("reference").asText(),venue,LocalDate.now().plusDays(7)));
        assertEquals(200,queued.statusCode(),queued.body());
        return json.readTree(queued.body()).get("reference").asText();
    }

    // Synthetic database fixture only; the actual verification/consent API is covered in the preceding test.
    private UUID seedShare(UUID venue,UUID ref) {
        UUID verification=UUID.randomUUID();
        jdbc.update("UPDATE enquiry_review_requests SET status='CHECKED',reviewed_at=now() WHERE reference=?",ref);
        jdbc.update("INSERT INTO enquiry_owner_verifications(id,venue_id,owner_profile_id) SELECT ?,id,owner_profile_id FROM venues WHERE id=?",verification,venue);
        jdbc.update("INSERT INTO enquiry_owner_shares(review_reference,verification_id) VALUES (?,?)",ref,verification);
        return verification;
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
