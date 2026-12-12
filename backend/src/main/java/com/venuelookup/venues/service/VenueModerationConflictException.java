package com.venuelookup.venues.service;

public class VenueModerationConflictException extends RuntimeException {

	public VenueModerationConflictException() {
		super("The venue cannot transition from its current status");
	}
}
