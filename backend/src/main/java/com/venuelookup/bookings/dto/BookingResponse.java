package com.venuelookup.bookings.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import com.venuelookup.bookings.entity.BookingStatus;

public record BookingResponse(
		UUID id,
		String reference,
		UUID venueId,
		String venueName,
		LocalDate date,
		LocalTime start,
		LocalTime end,
		int guests,
		String event,
		BookingStatus status,
		BigDecimal estimatedTotal,
		BigDecimal estimatedDeposit,
		String message,
		Instant createdAt,
		Instant decidedAt,
		String decisionReason,
		boolean conflictsWithAccepted,
		CustomerSummary customer,
		String ownerBusinessName) {

	public record CustomerSummary(UUID id, String displayName, String email) {
	}
}
