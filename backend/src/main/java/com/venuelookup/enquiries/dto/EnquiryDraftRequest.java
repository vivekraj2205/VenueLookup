package com.venuelookup.enquiries.dto;

import java.time.LocalDate;
import java.util.UUID;
import java.util.List;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;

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
		boolean outsideCateringRequired,
        @Size(max=8) List<@NotNull @Pattern(regexp="^(?:food or refreshments|DJ or live music|games or activities|event date or date range|event duration|decor or venue style|discount or promotional terms|A/V equipment or projector)$") String> confirmationNeeds) {
	public EnquiryDraftRequest {
		confirmationNeeds = ConfirmationNeeds.normalize(confirmationNeeds);
		if (layout == null) layout = EnquiryLayout.UNSPECIFIED;
	}
    @AssertTrue
    public boolean isConfirmationNeedsUnique() {
        return confirmationNeeds.stream().distinct().count() == confirmationNeeds.size();
    }
}
