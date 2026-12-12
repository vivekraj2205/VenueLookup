package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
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

import com.venuelookup.venues.service.PublicVenueService;
import com.venuelookup.venues.service.VenueSearchCriteria;

import jakarta.persistence.EntityManagerFactory;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PublicVenueApiIT {

	private static final String JWT_SECRET = generateJwtSecret();

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
			.withDatabaseName("venue_lookup_public_api_test")
			.withUsername("test_runner")
			.withPassword(UUID.randomUUID().toString());

	@LocalServerPort
	private int port;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@Autowired
	private PublicVenueService venueService;

	private final HttpClient httpClient = HttpClient.newHttpClient();
	private UUID ownerProfileId;

	@DynamicPropertySource
	static void configureProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
		registry.add("app.security.jwt.secret-base64", () -> JWT_SECRET);
		registry.add("app.security.jwt.issuer", () -> "VenueLookup integration tests");
	}

	@BeforeEach
	void createOwnerProfile() {
		UUID userId = UUID.randomUUID();
		ownerProfileId = UUID.randomUUID();
		jdbcTemplate.update(
				"INSERT INTO users (id, email, display_name) VALUES (?, ?, ?)",
				userId, userId + "@example.test", "Test Owner");
		jdbcTemplate.update(
				"INSERT INTO venue_owner_profiles (id, user_id, business_name) VALUES (?, ?, ?)",
				ownerProfileId, userId, "Test Venue Co");
	}

	@Test
	void publicSearchAndDetailReturnOnlyApprovedVenuesWithAllRequestedFilters() throws Exception {
		UUID approved = createVenue(
				"Public Glasshouse", "Austin", "Modern loft", "HOUR", "180", "10", 80, true, true, "APPROVED");
		addAmenity(approved, "Parking");
		addAmenity(approved, "Wi-Fi");
		addEvent(approved, "Wedding");
		addImage(approved, "https://images.example.test/glasshouse.jpg", "Sunlit glasshouse", 0);
		addImage(approved, "https://images.example.test/glasshouse-room.jpg", "Dining room", 1);
		UUID pending = createVenue(
				"Pending Glasshouse", "Austin", "Loft", "HOUR", "100", "0", 120, true, true, "PENDING");
		addAmenity(pending, "Parking");
		addEvent(pending, "Wedding");

		String query = "/api/v1/venues?city=Austin&event=Wedding&guests=60&budget=800&space=indoor"
				+ "&amenities=Parking&amenities=Wi-Fi&size=1";
		HttpResponse<String> search = get(query);
		assertEquals(200, search.statusCode());
		assertTrue(search.body().contains("Public Glasshouse"));
		assertTrue(!search.body().contains("Pending Glasshouse"));
		assertTrue(search.body().contains("\"totalElements\":1"));
		assertTrue(search.body().contains("\"rating\":null"));
		assertTrue(search.body().contains("\"reviewCount\":0"));
		assertTrue(search.body().contains("\"total\":791"));

		HttpResponse<String> detail = get("/api/v1/venues/" + approved);
		assertEquals(200, detail.statusCode());
		assertTrue(detail.body().contains("\"images\":["));
		assertTrue(detail.body().contains("\"altText\":\"Dining room\""));
		assertTrue(detail.body().contains("\"Parking\""));
		assertTrue(detail.body().contains("\"Wedding\""));

		HttpResponse<String> hidden = get("/api/v1/venues/" + pending);
		assertEquals(404, hidden.statusCode());
		assertTrue(hidden.headers().firstValue("Content-Type").orElse("").startsWith("application/problem+json"));

		HttpResponse<String> invalidPageSize = get("/api/v1/venues?size=51");
		assertEquals(400, invalidPageSize.statusCode());
		assertTrue(invalidPageSize.body().contains("\"field\":\"size\""));
	}

	@Test
	void listingUsesBoundedQueriesInsteadOfPerVenueAssociationQueries() {
		for (int index = 0; index < 30; index++) {
			UUID venueId = createVenue(
					"Batch venue " + index, "BatchCity", "Studio", "HOUR", "100", "0", 40, true, false, "APPROVED");
			addAmenity(venueId, "Parking");
			addImage(venueId, "https://images.example.test/" + index + ".jpg", "Venue image " + index, 0);
			addEvent(venueId, "Birthday");
		}

		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		statistics.clear();
		var result = venueService.search(VenueSearchCriteria.create(
				"BatchCity", null, null, null, null, List.of(), "recommended", 0, 50));
		long statementCount = statistics.getPrepareStatementCount();

		assertEquals(30, result.totalElements());
		assertTrue(statementCount <= 5, "Expected at most five SQL statements, got " + statementCount);
	}

	@Test
	void cityStatusIndexSupportsSelectiveApprovedCityLookup() {
		List<Object[]> rows = new ArrayList<>();
		for (int index = 0; index < 2500; index++) {
			rows.add(new Object[] {
					UUID.randomUUID(),
					ownerProfileId,
					"Indexed venue " + index,
					"Hall",
					"1 Main St",
					"City-" + index,
					"TX",
					"Test description",
					"DAY",
					100,
					0,
					50,
					true,
					true,
					"APPROVED"
			});
		}
		rows.add(new Object[] {
				UUID.randomUUID(), ownerProfileId, "Index probe", "Hall", "1 Main St", "IndexProbeCity", "TX",
				"Test description", "DAY", 100, 0, 50, true, true, "APPROVED"
		});
		jdbcTemplate.batchUpdate("""
				INSERT INTO venues
					(id, owner_profile_id, name, venue_type, street_address, city, state_code, description,
					 pricing_unit, price, discount_percent, capacity, indoor, verified, status)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				""", rows);
		jdbcTemplate.execute("ANALYZE venues");

		String plan = jdbcTemplate.queryForList("""
				EXPLAIN (ANALYZE, BUFFERS)
				SELECT id FROM venues
				WHERE status = 'APPROVED' AND lower(city) = lower(?)
				""", String.class, "IndexProbeCity").stream().collect(Collectors.joining("\n"));

		assertTrue(plan.contains("ix_venues_status_city"), plan);
	}

	private UUID createVenue(
			String name,
			String city,
			String type,
			String pricingUnit,
			String price,
			String discount,
			int capacity,
			boolean indoor,
			boolean verified,
			String status) {
		UUID id = UUID.randomUUID();
		jdbcTemplate.update("""
				INSERT INTO venues
					(id, owner_profile_id, name, venue_type, street_address, city, state_code, description,
					 pricing_unit, price, discount_percent, capacity, indoor, verified, status)
				VALUES (?, ?, ?, ?, ?, ?, 'TX', 'A flexible test venue', ?, ?, ?, ?, ?, ?, ?)
				""",
				id, ownerProfileId, name, type, "1 Main St", city, pricingUnit,
				new BigDecimal(price), new BigDecimal(discount), capacity, indoor,
				verified, status);
		return id;
	}

	private void addAmenity(UUID venueId, String name) {
		jdbcTemplate.update(
				"INSERT INTO venue_amenities (id, venue_id, amenity_name) VALUES (?, ?, ?)",
				UUID.randomUUID(), venueId, name);
	}

	private void addEvent(UUID venueId, String eventType) {
		jdbcTemplate.update(
				"INSERT INTO venue_event_types (venue_id, event_type) VALUES (?, ?)",
				venueId, eventType);
	}

	private void addImage(UUID venueId, String url, String altText, int displayOrder) {
		jdbcTemplate.update("""
				INSERT INTO venue_images (id, venue_id, image_url, alt_text, display_order)
				VALUES (?, ?, ?, ?, ?)
				""", UUID.randomUUID(), venueId, url, altText, displayOrder);
	}

	private HttpResponse<String> get(String path) throws Exception {
		HttpRequest request = HttpRequest.newBuilder()
				.uri(URI.create("http://localhost:" + port + path))
				.GET()
				.build();
		return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
	}

	private static String generateJwtSecret() {
		byte[] secret = new byte[32];
		new SecureRandom().nextBytes(secret);
		return Base64.getEncoder().encodeToString(secret);
	}
}
