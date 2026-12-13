package com.venuelookup.bookings.dto;

import jakarta.validation.constraints.Size;

public record BookingDecisionRequest(@Size(max = 500) String reason) {
}
