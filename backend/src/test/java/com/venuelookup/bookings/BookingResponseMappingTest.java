package com.venuelookup.bookings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.venuelookup.bookings.dto.BookingResponse;
import com.venuelookup.bookings.entity.BookingRequest;
import com.venuelookup.bookings.entity.BookingStatus;
import com.venuelookup.bookings.repository.BookingRequestRepository;
import com.venuelookup.bookings.service.BookingService;
import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.service.UserAccountService;
import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.service.VenueBookingFacade;
import com.venuelookup.venues.service.VenueBookingInfo;

@ExtendWith(MockitoExtension.class)
class BookingResponseMappingTest {

	@Mock
	private BookingRequestRepository bookingRepository;

	@Mock
	private UserAccountService userAccountService;

	@Mock
	private VenueBookingFacade venueBookingFacade;

	@Test
	void ownerSeesCustomerSummaryAndPendingConflictFlag() {
		UUID viewerId = UUID.randomUUID();
		UUID bookingId = UUID.randomUUID();
		UUID venueId = UUID.randomUUID();
		User owner = mock(User.class);
		when(owner.getRole()).thenReturn(UserRole.OWNER);
		when(userAccountService.requireById(viewerId)).thenReturn(owner);
		BookingRequest booking = booking(bookingId, venueId, true);
		when(bookingRepository.findIdsWithAcceptedOverlap(
				List.of(bookingId), BookingStatus.PENDING, BookingStatus.ACCEPTED))
				.thenReturn(List.of(bookingId));
		when(venueBookingFacade.findBookingInfos(Set.of(venueId)))
				.thenReturn(Map.of(venueId, venueInfo(venueId)));

		BookingResponse response = service().responses(List.of(booking), viewerId).getFirst();

		assertEquals("Customer", response.customer().displayName());
		assertEquals("customer@example.test", response.customer().email());
		assertNull(response.ownerBusinessName());
		assertTrue(response.conflictsWithAccepted());
	}

	@Test
	void customerSeesOwnerBusinessNameButNoOtherCustomerDetails() {
		UUID viewerId = UUID.randomUUID();
		UUID venueId = UUID.randomUUID();
		User customer = mock(User.class);
		when(customer.getRole()).thenReturn(UserRole.CUSTOMER);
		when(userAccountService.requireById(viewerId)).thenReturn(customer);
		BookingRequest booking = booking(UUID.randomUUID(), venueId, false);
		when(venueBookingFacade.findBookingInfos(Set.of(venueId)))
				.thenReturn(Map.of(venueId, venueInfo(venueId)));

		BookingResponse response = service().responses(List.of(booking), viewerId).getFirst();

		assertNull(response.customer());
		assertEquals("Venue Company", response.ownerBusinessName());
		assertFalse(response.conflictsWithAccepted());
	}

	private BookingService service() {
		return new BookingService(
				bookingRepository,
				userAccountService,
				venueBookingFacade,
				java.time.Clock.systemUTC(),
				java.time.ZoneId.of("UTC"));
	}

	private BookingRequest booking(UUID bookingId, UUID venueId, boolean includeCustomer) {
		Venue venue = mock(Venue.class);
		when(venue.getId()).thenReturn(venueId);
		BookingRequest booking = mock(BookingRequest.class);
		when(booking.getId()).thenReturn(bookingId);
		when(booking.getVenue()).thenReturn(venue);
		if (includeCustomer) {
			User customer = mock(User.class);
			when(customer.getId()).thenReturn(UUID.randomUUID());
			when(customer.getDisplayName()).thenReturn("Customer");
			when(customer.getEmail()).thenReturn("customer@example.test");
			when(booking.getCustomer()).thenReturn(customer);
			when(booking.getStatus()).thenReturn(BookingStatus.PENDING);
		}
		when(booking.getReference()).thenReturn("VL-ABCD2345");
		when(booking.getBookingDate()).thenReturn(LocalDate.parse("2026-07-01"));
		when(booking.getStartTime()).thenReturn(LocalTime.parse("16:00"));
		when(booking.getEndTime()).thenReturn(LocalTime.parse("18:00"));
		when(booking.getGuestCount()).thenReturn(20);
		when(booking.getEventType()).thenReturn("Birthday");
		when(booking.getEstimatedTotal()).thenReturn(new BigDecimal("200"));
		when(booking.getEstimatedDeposit()).thenReturn(new BigDecimal("50"));
		when(booking.getRequestMessage()).thenReturn("");
		return booking;
	}

	private VenueBookingInfo venueInfo(UUID venueId) {
		return new VenueBookingInfo(
				null, venueId, "Venue", true, 50, Set.of("Birthday"),
				new BigDecimal("100"), com.venuelookup.venues.entity.PricingUnit.HOUR,
				BigDecimal.ZERO, UUID.randomUUID(), "Venue Company");
	}
}
