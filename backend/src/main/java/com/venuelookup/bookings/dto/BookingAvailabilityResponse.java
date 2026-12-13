package com.venuelookup.bookings.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public record BookingAvailabilityResponse(
		LocalDate from,
		LocalDate to,
		List<BlockedTimeRange> blocked) {

	public record BlockedTimeRange(LocalDate date, LocalTime start, LocalTime end) {
	}
}
