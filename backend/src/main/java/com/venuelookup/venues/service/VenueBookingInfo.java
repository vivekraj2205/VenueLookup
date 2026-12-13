package com.venuelookup.venues.service;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

import com.venuelookup.venues.entity.PricingUnit;
import com.venuelookup.venues.entity.Venue;

public record VenueBookingInfo(
		Venue venue,
		UUID venueId,
		String name,
		boolean approved,
		int capacity,
		Set<String> eventTypes,
		BigDecimal price,
		PricingUnit pricingUnit,
		BigDecimal discountPercent,
		UUID ownerUserId,
		String ownerBusinessName) {

	public VenueBookingInfo {
		eventTypes = Set.copyOf(eventTypes);
	}
}
