package com.venuelookup.enquiries.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.List;

/** No email, name, account identifier, contact or notification information. */
public record EnquiryReviewResponse(
        UUID reference, UUID draftReference, UUID venueId, LocalDate eventDate,
        Integer guestCount, EnquiryLayout layout, Boolean outsideCateringRequired, List<String> confirmationNeeds,
        String status, OffsetDateTime createdAt, OffsetDateTime withdrawnAt, OffsetDateTime reviewedAt) {
    public boolean matches(EnquiryReviewRequest request) {
        return !"WITHDRAWN".equals(status) && draftReference.equals(request.draftReference())
                && venueId.equals(request.venueId()) && eventDate.equals(request.eventDate())
                && guestCount.equals(request.guestCount()) && layout == request.layout()
                && outsideCateringRequired.equals(request.outsideCateringRequired())
                && confirmationNeeds.equals(request.confirmationNeeds());
    }
}
