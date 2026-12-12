package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.venuelookup.venues.entity.Amenity;
import com.venuelookup.venues.entity.VenueEventType;

class AmenityTest {

	@Test
	void acceptsOnlyCanonicalFrontendLabelsCaseInsensitively() {
		assertEquals(Amenity.WIFI, Amenity.fromLabel(" wi-fi "));
		assertEquals(Amenity.TABLES_AND_CHAIRS, Amenity.fromLabel("Tables & chairs"));
		assertThrows(IllegalArgumentException.class, () -> Amenity.fromLabel("Valet parking"));
		assertThrows(IllegalArgumentException.class, () -> Amenity.fromLabel(null));
	}

	@Test
	void mapsEventLabelsToExplicitDomainValues() {
		assertEquals(VenueEventType.CORPORATE_EVENT, VenueEventType.fromLabel("Corporate Event"));
		assertEquals(VenueEventType.BABY_SHOWER, VenueEventType.fromLabel("baby shower"));
		assertThrows(IllegalArgumentException.class, () -> VenueEventType.fromLabel("Concert"));
	}
}
