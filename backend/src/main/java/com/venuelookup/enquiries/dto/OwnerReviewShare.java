package com.venuelookup.enquiries.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

/** The owner never receives a customer identifier, private draft reference or contact. */
public final class OwnerReviewShare {
    private OwnerReviewShare() {}
    public record Verification(@NotNull UUID expectedOwnerProfileId,
            @NotNull @AssertTrue Boolean independentlyVerified) {}
    public record Consent(@NotNull UUID verificationId, @NotNull @AssertTrue Boolean agreedToOwnerReview) {}
    public record Recipient(UUID verificationId, String venueName, String businessName, OffsetDateTime sharedAt) {}
    public record OwnerEvent(UUID reference, UUID venueId, LocalDate eventDate, Integer guestCount,
            EnquiryLayout layout, boolean outsideCateringRequired) {}
}
