package com.venuelookup.bookings.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record BookingSubmissionRequest(
		@NotNull UUID venueId,
		String date,
		String start,
		String end,
		Integer guests,
		String event,
		String message) {
}
