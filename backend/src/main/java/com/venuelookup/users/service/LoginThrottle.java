package com.venuelookup.users.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

@Component
public class LoginThrottle {

	static final int MAX_FAILURES = 5;
	static final int MAX_KEYS = 10_000;
	static final Duration WINDOW = Duration.ofMinutes(15);

	private final Clock clock;
	private final Map<String, FailureWindow> failures = new LinkedHashMap<>();

	public LoginThrottle() {
		this(Clock.systemUTC());
	}

	LoginThrottle(Clock clock) {
		this.clock = clock;
	}

	public synchronized void checkAllowed(String email, String remoteAddress) {
		Instant now = clock.instant();
		evictExpired(now);
		FailureWindow window = failures.get(key(email, remoteAddress));
		if (window == null || window.count() < MAX_FAILURES) {
			return;
		}
		long secondsRemaining = Math.max(1, Duration.between(now, window.startedAt().plus(WINDOW)).toSeconds());
		throw new LoginThrottledException(secondsRemaining);
	}

	public synchronized void recordFailure(String email, String remoteAddress) {
		Instant now = clock.instant();
		evictExpired(now);
		String key = key(email, remoteAddress);
		FailureWindow current = failures.get(key);
		if (current != null && now.isBefore(current.startedAt().plus(WINDOW))) {
			failures.put(key, new FailureWindow(current.startedAt(), current.count() + 1));
		}
		else {
			failures.put(key, new FailureWindow(now, 1));
		}
		while (failures.size() > MAX_KEYS) {
			Iterator<String> iterator = failures.keySet().iterator();
			iterator.next();
			iterator.remove();
		}
	}

	public synchronized void recordSuccess(String email, String remoteAddress) {
		failures.remove(key(email, remoteAddress));
	}

	private void evictExpired(Instant now) {
		failures.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().startedAt().plus(WINDOW)));
	}

	private String key(String email, String remoteAddress) {
		return email.trim().toLowerCase(Locale.ROOT) + '\u0000' + remoteAddress;
	}

	private record FailureWindow(Instant startedAt, int count) {
	}
}
