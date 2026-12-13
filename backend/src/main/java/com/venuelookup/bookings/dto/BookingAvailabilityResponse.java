package com.venuelookup.bookings.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

public record BookingAvailabilityResponse(
		@Schema(description = "First inclusive calendar date", example = "2026-07-01")
		LocalDate from,
		@Schema(description = "Last inclusive calendar date", example = "2026-07-31")
		LocalDate to,
		@Schema(description = "Accepted time ranges only; contains no booking identifiers or customer information")
		List<BlockedTimeRange> blocked) {

	public record BlockedTimeRange(
			@Schema(example = "2026-07-18") LocalDate date,
			@Schema(example = "16:00") LocalTime start,
			@Schema(example = "20:00") LocalTime end) {
	}
}
