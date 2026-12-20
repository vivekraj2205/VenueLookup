package com.venuelookup.enquiries.service;

public class EnquiryVenueIneligibleException extends RuntimeException {

	public EnquiryVenueIneligibleException() {
		super("Choose an approved venue that fits your guest count, layout and catering requirements.");
	}
}
