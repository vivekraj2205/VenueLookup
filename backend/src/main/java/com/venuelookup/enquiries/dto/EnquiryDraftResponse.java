package com.venuelookup.enquiries.dto;

import java.time.LocalDate;
import java.util.UUID;
import java.util.List;

public record EnquiryDraftResponse(
		UUID reference, UUID venueId, LocalDate eventDate, int guestCount,
		EnquiryLayout layout, boolean outsideCateringRequired, List<String> confirmationNeeds) {
}
