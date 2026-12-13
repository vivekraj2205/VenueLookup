package com.venuelookup.bookings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.venuelookup.bookings.service.BookingAvailabilityService;
import com.venuelookup.bookings.service.BookingInputException;
import com.venuelookup.bookings.repository.BookingRequestRepository;
import com.venuelookup.venues.service.VenueBookingFacade;
import com.venuelookup.venues.service.VenueNotFoundException;

@ExtendWith(MockitoExtension.class)
class BookingAvailabilityServiceTest {

	@Mock
	private BookingRequestRepository bookingRepository;

	@Mock
	private VenueBookingFacade venueBookingFacade;

	@Test
	void acceptsAtMostThirtyOneInclusiveCalendarDays() {
		BookingAvailabilityService service = new BookingAvailabilityService(
				bookingRepository, venueBookingFacade);

		assertThrows(
				BookingInputException.class,
				() -> service.availability(
						UUID.randomUUID(),
						LocalDate.parse("2026-07-01"),
						LocalDate.parse("2026-08-01")));

		verifyNoInteractions(bookingRepository, venueBookingFacade);
	}

	@Test
	void permitsThirtyOneInclusiveCalendarDaysBeforeCheckingVenue() {
		BookingAvailabilityService service = new BookingAvailabilityService(
				bookingRepository, venueBookingFacade);

		var exception = assertThrows(
				VenueNotFoundException.class,
				() -> service.availability(
						UUID.randomUUID(),
						LocalDate.parse("2026-07-01"),
						LocalDate.parse("2026-07-31")));

		assertEquals("Venue not found", exception.getMessage());
	}
}
