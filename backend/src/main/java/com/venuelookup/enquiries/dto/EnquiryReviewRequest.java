package com.venuelookup.enquiries.dto;

import java.time.LocalDate;
import java.util.UUID;
import java.util.List;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** The exact saved draft the customer saw and a stable retry key. */
public record EnquiryReviewRequest(
        @NotNull UUID requestKey, @NotNull UUID draftReference, @NotNull UUID venueId,
        @NotNull LocalDate eventDate, @NotNull @Min(1) @Max(10000) Integer guestCount,
        @NotNull EnquiryLayout layout, @NotNull Boolean outsideCateringRequired,
        @AssertTrue boolean agreedToInternalReview,
        @Size(max=8) List<@NotNull @Pattern(regexp="^(?:food or refreshments|DJ or live music|games or activities|event date or date range|event duration|decor or venue style|discount or promotional terms|A/V equipment or projector)$") String> confirmationNeeds) {
    public EnquiryReviewRequest { confirmationNeeds = ConfirmationNeeds.normalize(confirmationNeeds); }
    @AssertTrue
    public boolean isConfirmationNeedsUnique() {
        return confirmationNeeds.stream().distinct().count() == confirmationNeeds.size();
    }
}
