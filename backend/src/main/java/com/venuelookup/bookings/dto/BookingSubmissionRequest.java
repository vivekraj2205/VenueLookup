package com.venuelookup.bookings.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

import io.swagger.v3.oas.annotations.media.Schema;

public record BookingSubmissionRequest(
		@NotNull @Schema(description = "Approved venue UUID", example = "9c60131b-ecf3-4f8d-92cb-80ed6ed9ce10") UUID venueId,
		@Schema(description = "Venue-local booking date", example = "2026-07-18") String date,
		@Schema(description = "Venue-local start time in HH:mm format", example = "16:00") String start,
		@Schema(description = "Venue-local end time in HH:mm format", example = "20:00") String end,
		@Schema(description = "Number of guests", example = "42") Integer guests,
		@Schema(description = "Event type explicitly supported by this venue", example = "Birthday") String event,
		@Schema(description = "Optional note for the venue owner", example = "We are planning a relaxed birthday dinner.")
		String message) {
}
