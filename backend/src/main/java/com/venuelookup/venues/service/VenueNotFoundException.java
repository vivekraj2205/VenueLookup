package com.venuelookup.venues.service;

public class VenueNotFoundException extends RuntimeException {

	public VenueNotFoundException() {
		super("Venue not found");
	}
}
