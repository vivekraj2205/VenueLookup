package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import com.venuelookup.venues.seed.DevVenueSeeder;

class DevVenueSeederProfileTest {

	@Test
	void developmentSeederIsNotRegisteredOutsideDevProfile() {
		assertNotRegistered();
		for (String profile : List.of("test", "prod")) {
			assertNotRegistered(profile);
		}
	}

	private void assertNotRegistered(String... profiles) {
		try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
			if (profiles.length > 0) {
				context.getEnvironment().setActiveProfiles(profiles);
			}
			context.register(DevVenueSeeder.class);
			context.refresh();

			assertFalse(context.getBeansOfType(DevVenueSeeder.class).containsKey("devVenueSeeder"));
		}
	}
}
