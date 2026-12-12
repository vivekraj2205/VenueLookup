package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import com.venuelookup.venues.seed.DevVenueSeeder;

class DevVenueSeederProfileTest {

	@Test
	void developmentSeederIsNotRegisteredOutsideDevProfile() {
		for (String profile : List.of("test", "prod")) {
			try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
				context.getEnvironment().setActiveProfiles(profile);
				context.register(DevVenueSeeder.class);
				context.refresh();

				assertFalse(context.getBeansOfType(DevVenueSeeder.class).containsKey("devVenueSeeder"));
			}
		}
	}
}
