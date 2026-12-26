package com.venuelookup.enquiries.dto;

import java.time.LocalDate;
import java.util.UUID;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** The exact saved draft the customer saw and a stable retry key. */
public record EnquiryReviewRequest(
        @NotNull UUID requestKey, @NotNull UUID draftReference, @NotNull UUID venueId,
        @NotNull LocalDate eventDate, @NotNull @Min(1) @Max(10000) Integer guestCount,
        @NotNull EnquiryLayout layout, @NotNull Boolean outsideCateringRequired,
        @AssertTrue boolean agreedToInternalReview) {}
