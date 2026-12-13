package com.venuelookup.bookings.dto;

import jakarta.validation.constraints.Size;

import io.swagger.v3.oas.annotations.media.Schema;

public record BookingDecisionRequest(
		@Size(max = 500)
		@Schema(description = "Optional decision reason, up to 500 characters", example = "The requested time is available.")
		String reason) {
}
