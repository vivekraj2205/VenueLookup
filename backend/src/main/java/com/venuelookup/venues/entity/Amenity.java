package com.venuelookup.venues.entity;

import java.util.Arrays;

public enum Amenity {
	PARKING("Parking"),
	KITCHEN("Kitchen"),
	WIFI("Wi-Fi"),
	POOL("Pool"),
	WHEELCHAIR_ACCESS("Wheelchair access"),
	OUTDOOR_SPACE("Outdoor space"),
	AIR_CONDITIONING("Air conditioning"),
	TABLES_AND_CHAIRS("Tables & chairs"),
	SOUND_SYSTEM("Sound system"),
	PET_FRIENDLY("Pet friendly"),
	NEAR_AIRPORT("Near airport");

	private final String label;

	Amenity(String label) {
		this.label = label;
	}

	public String label() {
		return label;
	}

	public static Amenity fromLabel(String label) {
		return Arrays.stream(values())
				.filter(amenity -> amenity.label.equalsIgnoreCase(label == null ? "" : label.trim()))
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Unsupported venue amenity"));
	}
}
