package com.venuelookup.venues.dto;

import java.util.UUID;

public record CatalogueMatch(
		UUID venueId, String name, String city, String state, int generalCapacity,
		VenueFitFacts facts, boolean needsConfirmation) {
}
