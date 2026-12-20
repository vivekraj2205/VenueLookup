package com.venuelookup.enquiries.dto;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record EnquiryDraftRequest(
		@NotNull UUID venueId,
		@NotNull @FutureOrPresent LocalDate eventDate,
		@NotNull @Positive Integer guestCount,
		@AssertTrue boolean agreedToSave,
		EnquiryLayout layout,
		boolean outsideCateringRequired) {
	public EnquiryDraftRequest {
		if (layout == null) layout = EnquiryLayout.UNSPECIFIED;
	}
}
