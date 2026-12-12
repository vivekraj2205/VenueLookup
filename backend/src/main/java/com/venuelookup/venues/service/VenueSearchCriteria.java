package com.venuelookup.venues.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.venuelookup.venues.entity.Amenity;
import com.venuelookup.venues.entity.VenueEventType;

public record VenueSearchCriteria(
		String city,
		VenueEventType event,
		Integer guests,
		BigDecimal budget,
		Boolean indoor,
		Set<Amenity> amenities,
		VenueSort sort,
		int page,
		int size) {

	public static VenueSearchCriteria create(
			String city,
			String event,
			Integer guests,
			BigDecimal budget,
			String space,
			List<String> amenities,
			String sort,
			int page,
			int size) {
		if (guests != null && guests < 1) {
			throw new InvalidVenueSearchException("guests", "positive", "Guest count must be positive");
		}
		if (budget != null && budget.signum() <= 0) {
			throw new InvalidVenueSearchException("budget", "positive", "Budget must be positive");
		}
		if (page < 0) {
			throw new InvalidVenueSearchException("page", "minimum", "Page must be zero or greater");
		}
		if (size < 1 || size > 50) {
			throw new InvalidVenueSearchException("size", "range", "Page size must be between 1 and 50");
		}

		VenueEventType parsedEvent = parseEvent(event);
		Boolean isIndoor = parseSpace(space);
		Set<Amenity> parsedAmenities = (amenities == null ? List.<String>of() : amenities).stream()
				.filter(value -> value != null && !value.isBlank())
				.map(VenueSearchCriteria::parseAmenity)
				.collect(Collectors.toUnmodifiableSet());
		String normalizedCity = city == null || city.isBlank() ? null : city.trim();
		return new VenueSearchCriteria(
				normalizedCity, parsedEvent, guests, budget, isIndoor, parsedAmenities, VenueSort.parse(sort), page, size);
	}

	private static VenueEventType parseEvent(String event) {
		if (event == null || event.isBlank()) {
			return null;
		}
		try {
			return VenueEventType.fromLabel(event);
		}
		catch (IllegalArgumentException exception) {
			throw new InvalidVenueSearchException("event", "unsupported_value", "Unsupported event type");
		}
	}

	private static Boolean parseSpace(String space) {
		if (space == null || space.isBlank()) {
			return null;
		}
		return switch (space.trim().toLowerCase(java.util.Locale.ROOT)) {
			case "indoor" -> true;
			case "outdoor" -> false;
			default -> throw new InvalidVenueSearchException(
					"space", "unsupported_value", "Space must be indoor or outdoor");
		};
	}

	private static Amenity parseAmenity(String amenity) {
		try {
			return Amenity.fromLabel(amenity);
		}
		catch (IllegalArgumentException exception) {
			throw new InvalidVenueSearchException("amenities", "unsupported_value", "Unsupported venue amenity");
		}
	}
}
