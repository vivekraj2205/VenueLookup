package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.venuelookup.venues.entity.VenueStatus;

class VenueStatusTest {

	@Test
	void allowsOnlyDefinedModerationTransitions() {
		assertEquals(VenueStatus.APPROVED, VenueStatus.PENDING.approve());
		assertEquals(VenueStatus.REJECTED, VenueStatus.PENDING.reject());
		assertEquals(VenueStatus.PENDING, VenueStatus.REJECTED.resubmit());
		assertEquals(VenueStatus.PENDING, VenueStatus.APPROVED.afterMaterialEdit());
		assertEquals(VenueStatus.PENDING, VenueStatus.PENDING.afterMaterialEdit());
		assertEquals(VenueStatus.REJECTED, VenueStatus.REJECTED.afterMaterialEdit());

		assertThrows(IllegalStateException.class, VenueStatus.APPROVED::approve);
		assertThrows(IllegalStateException.class, VenueStatus.REJECTED::reject);
		assertThrows(IllegalStateException.class, VenueStatus.APPROVED::resubmit);
		assertThrows(IllegalStateException.class, VenueStatus.PENDING::resubmit);
	}
}
