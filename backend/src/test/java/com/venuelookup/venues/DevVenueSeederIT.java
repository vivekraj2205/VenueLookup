package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.venuelookup.users.repository.VenueOwnerProfileRepository;
import com.venuelookup.venues.entity.VenueStatus;
import com.venuelookup.venues.repository.VenueModerationEventRepository;
import com.venuelookup.venues.repository.VenueRepository;
import com.venuelookup.venues.seed.DevVenueSeeder;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@ActiveProfiles("dev")
class DevVenueSeederIT {

	private static final String JWT_SECRET = generateJwtSecret();

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
			.withDatabaseName("venue_lookup_dev_seed_test")
			.withUsername("test_runner")
			.withPassword(UUID.randomUUID().toString());

	@Autowired
	private VenueRepository venueRepository;

	@Autowired
	private VenueOwnerProfileRepository ownerProfileRepository;

	@Autowired
	private VenueModerationEventRepository moderationEventRepository;

	@Autowired
	private DevVenueSeeder devVenueSeeder;

	@DynamicPropertySource
	static void configureProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
		registry.add("app.security.jwt.secret-base64", () -> JWT_SECRET);
		registry.add("app.security.jwt.issuer", () -> "VenueLookup development seed test");
	}

	@Test
	void seedsFrontendVenuesAndIsIdempotent() throws Exception {
		assertEquals(14, venueRepository.count());
		assertEquals(12, venueRepository.findAllByStatus(VenueStatus.APPROVED,
				org.springframework.data.domain.PageRequest.of(0, 20)).getTotalElements());
		assertEquals(1, venueRepository.findAllByStatus(VenueStatus.PENDING,
				org.springframework.data.domain.PageRequest.of(0, 20)).getTotalElements());
		assertEquals(1, venueRepository.findAllByStatus(VenueStatus.REJECTED,
				org.springframework.data.domain.PageRequest.of(0, 20)).getTotalElements());
		assertEquals(3, ownerProfileRepository.count());
		assertEquals(13, moderationEventRepository.count());

		devVenueSeeder.run(new DefaultApplicationArguments(new String[0]));

		assertEquals(14, venueRepository.count());
		assertEquals(13, moderationEventRepository.count());
	}

	private static String generateJwtSecret() {
		byte[] secret = new byte[32];
		new SecureRandom().nextBytes(secret);
		return Base64.getEncoder().encodeToString(secret);
	}
}
