package com.venuelookup.venues.dto;

import java.util.List;
import java.util.UUID;

public record CatalogueMatch(
		UUID venueId, String name, String city, String state, int generalCapacity,
		VenueFitFacts facts, boolean needsConfirmation, String matchedEvent, String matchedSpace, List<String> matchedAmenities, Long budgetLimitUsdCents, VenueBudgetFloor budgetFloor, String country) {
}
