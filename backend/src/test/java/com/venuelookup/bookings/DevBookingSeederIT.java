package com.venuelookup.bookings;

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

import com.venuelookup.bookings.entity.BookingStatus;
import com.venuelookup.bookings.repository.BookingEventRepository;
import com.venuelookup.bookings.repository.BookingRequestRepository;
import com.venuelookup.bookings.seed.DevBookingSeeder;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@ActiveProfiles("dev")
class DevBookingSeederIT {

	private static final String JWT_SECRET = generateJwtSecret();

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
			.withDatabaseName("venue_lookup_dev_booking_seed_test")
			.withUsername("test_runner")
			.withPassword(UUID.randomUUID().toString());

	@Autowired
	private BookingRequestRepository bookingRepository;

	@Autowired
	private BookingEventRepository bookingEventRepository;

	@Autowired
	private DevBookingSeeder devBookingSeeder;

	@DynamicPropertySource
	static void configureProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
		registry.add("app.security.jwt.secret-base64", () -> JWT_SECRET);
		registry.add("app.security.jwt.issuer", () -> "VenueLookup development booking seed test");
	}

	@Test
	void seedsSampleBookingsAndIsIdempotent() throws Exception {
		assertEquals(2, bookingRepository.count());
		assertEquals(1, bookingRepository.findAll().stream()
				.filter(booking -> booking.getStatus() == BookingStatus.PENDING).count());
		assertEquals(1, bookingRepository.findAll().stream()
				.filter(booking -> booking.getStatus() == BookingStatus.ACCEPTED).count());
		assertEquals(1, bookingEventRepository.count());

		devBookingSeeder.run(new DefaultApplicationArguments(new String[0]));

		assertEquals(2, bookingRepository.count());
		assertEquals(1, bookingEventRepository.count());
	}

	private static String generateJwtSecret() {
		byte[] secret = new byte[32];
		new SecureRandom().nextBytes(secret);
		return Base64.getEncoder().encodeToString(secret);
	}
}
