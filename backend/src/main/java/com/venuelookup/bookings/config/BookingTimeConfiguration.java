package com.venuelookup.bookings.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BookingTimeConfiguration {

	@Bean
	Clock bookingClock() {
		return Clock.systemUTC();
	}

	@Bean
	ZoneId bookingZone(@Value("${app.booking.default-zone:America/Chicago}") String zone) {
		return ZoneId.of(zone);
	}
}
