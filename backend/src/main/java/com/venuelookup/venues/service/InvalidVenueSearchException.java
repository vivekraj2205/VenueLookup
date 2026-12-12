package com.venuelookup.venues.service;

public class InvalidVenueSearchException extends RuntimeException {

	private final String field;
	private final String code;

	public InvalidVenueSearchException(String field, String code, String message) {
		super(message);
		this.field = field;
		this.code = code;
	}

	public String getField() {
		return field;
	}

	public String getCode() {
		return code;
	}
}
