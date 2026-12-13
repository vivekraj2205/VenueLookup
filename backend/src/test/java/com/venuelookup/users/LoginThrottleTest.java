package com.venuelookup.users.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class LoginThrottleTest {

	@Test
	void appliesLimitPerNormalizedEmailAndIpAndClearsAfterSuccess() {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-13T00:00:00Z"));
		LoginThrottle throttle = new LoginThrottle(clock);
		for (int attempt = 0; attempt < 5; attempt++) {
			throttle.recordFailure(" Guest@Example.test ", "192.0.2.1");
		}

		LoginThrottledException limited = assertThrows(LoginThrottledException.class,
				() -> throttle.checkAllowed("guest@example.test", "192.0.2.1"));
		assertTrue(limited.getRetryAfterSeconds() > 0);
		throttle.checkAllowed("guest@example.test", "192.0.2.2");
		throttle.recordSuccess("guest@example.test", "192.0.2.1");
		throttle.checkAllowed("guest@example.test", "192.0.2.1");
	}

	@Test
	void resetsExpiredFailureWindow() {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-13T00:00:00Z"));
		LoginThrottle throttle = new LoginThrottle(clock);
		for (int attempt = 0; attempt < 5; attempt++) {
			throttle.recordFailure("guest@example.test", "192.0.2.1");
		}
		clock.advance(Duration.ofMinutes(15));

		throttle.checkAllowed("guest@example.test", "192.0.2.1");
	}

	private static final class MutableClock extends Clock {

		private Instant current;

		private MutableClock(Instant current) {
			this.current = current;
		}

		@Override
		public ZoneOffset getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return current;
		}

		private void advance(Duration duration) {
			current = current.plus(duration);
		}
	}
}
