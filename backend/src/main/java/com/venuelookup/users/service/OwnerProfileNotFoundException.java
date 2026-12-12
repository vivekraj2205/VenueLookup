package com.venuelookup.users.service;

public class OwnerProfileNotFoundException extends RuntimeException {

	public OwnerProfileNotFoundException() {
		super("Owner profile not found");
	}
}
