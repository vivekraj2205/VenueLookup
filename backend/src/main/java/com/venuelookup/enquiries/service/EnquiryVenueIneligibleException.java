package com.venuelookup.enquiries.service;

public class EnquiryVenueIneligibleException extends RuntimeException {

	public EnquiryVenueIneligibleException() {
		super("Choose an approved venue that can accommodate your guest count.");
	}
}
