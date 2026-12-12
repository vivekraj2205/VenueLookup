package com.venuelookup.venues.service;

public enum VenueSort {
	RECOMMENDED,
	PRICE_ASC,
	PRICE_DESC,
	RATING;

	public static VenueSort parse(String value) {
		return switch (value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT)) {
			case "", "recommended" -> RECOMMENDED;
			case "price-asc" -> PRICE_ASC;
			case "price-desc" -> PRICE_DESC;
			case "rating" -> RATING;
			default -> throw new InvalidVenueSearchException("sort", "unsupported_value", "Unsupported sort option");
		};
	}
}
