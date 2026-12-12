package com.venuelookup.venues.dto;

import com.venuelookup.venues.entity.VenueStatus;

public record OwnerVenueResponse(
		VenueResponse venue,
		VenueStatus status,
		String rejectionReason) {
}
