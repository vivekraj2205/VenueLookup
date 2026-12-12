package com.venuelookup.venues.entity;

import java.util.Arrays;

public enum VenueEventType {
	BIRTHDAY("Birthday"),
	WEDDING("Wedding"),
	BABY_SHOWER("Baby Shower"),
	CORPORATE_EVENT("Corporate Event"),
	ENGAGEMENT("Engagement"),
	PRIVATE_PARTY("Private Party"),
	PHOTOSHOOT("Photoshoot"),
	WORKSHOP("Workshop");

	private final String label;

	VenueEventType(String label) {
		this.label = label;
	}

	public String label() {
		return label;
	}

	public static VenueEventType fromLabel(String label) {
		return Arrays.stream(values())
				.filter(type -> type.label.equalsIgnoreCase(label == null ? "" : label.trim()))
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Unsupported event type"));
	}
}
