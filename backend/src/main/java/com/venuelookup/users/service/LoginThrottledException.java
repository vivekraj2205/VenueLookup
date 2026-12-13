package com.venuelookup.users.service;

public class LoginThrottledException extends RuntimeException {

	private final long retryAfterSeconds;

	public LoginThrottledException(long retryAfterSeconds) {
		super("Too many failed login attempts");
		this.retryAfterSeconds = retryAfterSeconds;
	}

	public long getRetryAfterSeconds() {
		return retryAfterSeconds;
	}
}
