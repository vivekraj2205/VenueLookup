package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.venuelookup.venues.entity.Amenity;
import com.venuelookup.venues.entity.VenueEventType;
import com.venuelookup.venues.service.InvalidVenueSearchException;
import com.venuelookup.venues.service.VenueSearchCriteria;
import com.venuelookup.venues.service.VenueSort;

class VenueSearchCriteriaTest {

	@Test
	void parsesAndNormalizesSupportedSearchCriteria() {
		VenueSearchCriteria criteria = VenueSearchCriteria.create(
				" Austin ", "wedding", 50, new BigDecimal("900"), "indoor",
				List.of("Parking", " wi-fi "), "price-asc", 1, 25);

		assertEquals("Austin", criteria.city());
		assertEquals(VenueEventType.WEDDING, criteria.event());
		assertEquals(50, criteria.guests());
		assertEquals(Boolean.TRUE, criteria.indoor());
		assertEquals(java.util.Set.of(Amenity.PARKING, Amenity.WIFI), criteria.amenities());
		assertEquals(VenueSort.PRICE_ASC, criteria.sort());
		assertEquals(1, criteria.page());
		assertEquals(25, criteria.size());
	}

	@Test
	void rejectsUnknownFiltersAndOutOfRangePaginationAsFieldErrors() {
		assertEquals("event", assertThrows(InvalidVenueSearchException.class,
				() -> criteria("Concert", null, 0, 20)).getField());
		assertEquals("space", assertThrows(InvalidVenueSearchException.class,
				() -> VenueSearchCriteria.create(null, null, null, null, "mixed", null, null, 0, 20)).getField());
		assertEquals("amenities", assertThrows(InvalidVenueSearchException.class,
				() -> VenueSearchCriteria.create(null, null, null, null, null, List.of("Valet"), null, 0, 20)).getField());
		assertEquals("size", assertThrows(InvalidVenueSearchException.class,
				() -> criteria(null, null, 0, 51)).getField());
	}

	private VenueSearchCriteria criteria(String event, String space, int page, int size) {
		return VenueSearchCriteria.create(null, event, null, null, space, null, "recommended", page, size);
	}
}
