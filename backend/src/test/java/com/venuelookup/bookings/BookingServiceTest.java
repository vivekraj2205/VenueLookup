package com.venuelookup.bookings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.venuelookup.bookings.dto.BookingSubmissionRequest;
import com.venuelookup.bookings.entity.BookingRequest;
import com.venuelookup.bookings.repository.BookingRequestRepository;
import com.venuelookup.bookings.service.BookingInputException;
import com.venuelookup.bookings.service.BookingConflictException;
import com.venuelookup.bookings.service.BookingService;
import com.venuelookup.users.entity.User;
import com.venuelookup.users.service.UserAccountService;
import com.venuelookup.venues.entity.PricingUnit;
import com.venuelookup.venues.service.VenueBookingFacade;
import com.venuelookup.venues.service.VenueBookingInfo;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

	@Mock
	private BookingRequestRepository bookingRepository;

	@Mock
	private UserAccountService userAccountService;

	@Mock
	private VenueBookingFacade venueBookingFacade;

	@Test
	void checksBookabilityBeforeDateAndReturnsStableFieldError() {
		UUID venueId = UUID.randomUUID();
		BookingSubmissionRequest request = new BookingSubmissionRequest(
				venueId, "not-a-date", "16:00", "20:00", 20, "Birthday", "");
		when(venueBookingFacade.findBookingInfo(venueId)).thenReturn(Optional.empty());

		BookingInputException exception = assertThrows(
				BookingInputException.class, () -> service().submit(UUID.randomUUID(), request));

		assertEquals("venue_not_bookable", exception.getCode());
		assertEquals("venueId", exception.getField());
		verify(venueBookingFacade).findBookingInfo(venueId);
		verifyNoInteractions(bookingRepository, userAccountService);
	}

	@Test
	void rejectsMalformedCalendarDateBeforeCheckingTimesOrCapacity() {
		UUID venueId = UUID.randomUUID();
		when(venueBookingFacade.findBookingInfo(venueId)).thenReturn(Optional.of(approvedVenue(venueId)));
		BookingSubmissionRequest request = new BookingSubmissionRequest(
				venueId, "2026-02-30", "not-time", "also-not-time", -1, "Unsupported", "");
		BookingInputException exception = assertThrows(
				BookingInputException.class, () -> service().submit(UUID.randomUUID(), request));

		assertEquals("invalid_date", exception.getCode());
		assertEquals("date", exception.getField());
		verify(venueBookingFacade).findBookingInfo(venueId);
		verifyNoInteractions(bookingRepository, userAccountService);
	}

	@Test
	void acceptsTodayAccordingToConfiguredBookingZone() {
		UUID venueId = UUID.randomUUID();
		when(venueBookingFacade.findBookingInfo(venueId)).thenReturn(Optional.of(approvedVenue(venueId)));
		BookingSubmissionRequest request = new BookingSubmissionRequest(
				venueId, "2026-01-01", "not-time", "20:00", 20, "Birthday", "");
		BookingService service = service(
				Clock.fixed(Instant.parse("2026-01-02T02:00:00Z"), ZoneId.of("UTC")),
				ZoneId.of("America/Chicago"));

		BookingInputException exception = assertThrows(
				BookingInputException.class, () -> service.submit(UUID.randomUUID(), request));

		assertEquals("invalid_time_range", exception.getCode());
		assertEquals("start", exception.getField());
	}

	@Test
	void rejectsInvalidTimeBeforeCapacityAndEventChecks() {
		UUID venueId = UUID.randomUUID();
		when(venueBookingFacade.findBookingInfo(venueId)).thenReturn(Optional.of(approvedVenue(venueId)));
		BookingSubmissionRequest request = new BookingSubmissionRequest(
				venueId, "2026-01-02", "25:00", "24:00", 100, "Unsupported", "");

		BookingInputException exception = assertThrows(
				BookingInputException.class, () -> service().submit(UUID.randomUUID(), request));

		assertEquals("invalid_time_range", exception.getCode());
		assertEquals("start", exception.getField());
		verifyNoInteractions(bookingRepository, userAccountService);
	}

	@Test
	void rejectsGuestCapacityBeforeUnsupportedEventType() {
		UUID venueId = UUID.randomUUID();
		when(venueBookingFacade.findBookingInfo(venueId)).thenReturn(Optional.of(approvedVenue(venueId)));
		BookingSubmissionRequest request = new BookingSubmissionRequest(
				venueId, "2026-01-02", "16:00", "18:00", 51, "Unsupported", "");

		BookingInputException exception = assertThrows(
				BookingInputException.class, () -> service().submit(UUID.randomUUID(), request));

		assertEquals("capacity_exceeded", exception.getCode());
		assertEquals("guests", exception.getField());
		verifyNoInteractions(bookingRepository, userAccountService);
	}

	@Test
	void rejectsAnEventNotExplicitlySupportedByTheVenue() {
		UUID venueId = UUID.randomUUID();
		when(venueBookingFacade.findBookingInfo(venueId)).thenReturn(Optional.of(approvedVenue(venueId)));
		BookingSubmissionRequest request = new BookingSubmissionRequest(
				venueId, "2026-01-02", "16:00", "18:00", 20, "Wedding", "");

		BookingInputException exception = assertThrows(
				BookingInputException.class, () -> service().submit(UUID.randomUUID(), request));

		assertEquals("event_not_supported", exception.getCode());
		assertEquals("event", exception.getField());
		verifyNoInteractions(bookingRepository, userAccountService);
	}

	@Test
	void computesDurationAwarePriceAndDepositOnTheServer() {
		UUID customerId = UUID.randomUUID();
		UUID venueId = UUID.randomUUID();
		when(venueBookingFacade.findBookingInfo(venueId)).thenReturn(Optional.of(approvedVenue(venueId)));
		when(bookingRepository.existsOverlappingBooking(
				venueId, LocalDate.parse("2026-01-02"),
				com.venuelookup.bookings.entity.BookingStatus.ACCEPTED,
				LocalTime.parse("16:00"), LocalTime.parse("18:30"))).thenReturn(false);
		when(bookingRepository.existsByCustomer_IdAndVenue_IdAndBookingDateAndStartTimeAndEndTimeAndStatus(
				org.mockito.ArgumentMatchers.eq(customerId),
				org.mockito.ArgumentMatchers.eq(venueId),
				org.mockito.ArgumentMatchers.eq(LocalDate.parse("2026-01-02")),
				org.mockito.ArgumentMatchers.eq(LocalTime.parse("16:00")),
				org.mockito.ArgumentMatchers.eq(LocalTime.parse("18:30")),
				any())).thenReturn(false);
		when(bookingRepository.countByCustomer_IdAndStatus(
				customerId, com.venuelookup.bookings.entity.BookingStatus.PENDING)).thenReturn(0L);
		when(userAccountService.requireById(customerId)).thenReturn(org.mockito.Mockito.mock(User.class));
		when(bookingRepository.saveAndFlush(any(BookingRequest.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));
		BookingSubmissionRequest request = new BookingSubmissionRequest(
				venueId, "2026-01-02", "16:00", "18:30", 20, "Birthday", "Birthday gathering");

		var response = service().submit(customerId, request);

		assertEquals(0, new BigDecimal("330.00").compareTo(response.estimatedTotal()));
		assertEquals(0, new BigDecimal("83").compareTo(response.estimatedDeposit()));
		assertEquals(LocalDate.parse("2026-01-02"), response.date());
		assertEquals("PENDING", response.status().name());
	}

	@Test
	void acceptedOverlapWinsBeforeDuplicateAndPendingLimitChecks() {
		UUID customerId = UUID.randomUUID();
		UUID venueId = UUID.randomUUID();
		when(venueBookingFacade.findBookingInfo(venueId)).thenReturn(Optional.of(approvedVenue(venueId)));
		when(bookingRepository.existsOverlappingBooking(
				venueId, LocalDate.parse("2026-01-02"),
				com.venuelookup.bookings.entity.BookingStatus.ACCEPTED,
				LocalTime.parse("16:00"), LocalTime.parse("18:00"))).thenReturn(true);
		BookingSubmissionRequest request = new BookingSubmissionRequest(
				venueId, "2026-01-02", "16:00", "18:00", 20, "Birthday", "");

		BookingConflictException exception = assertThrows(
				BookingConflictException.class, () -> service().submit(customerId, request));

		assertEquals("slot_unavailable", exception.getCode());
		verify(bookingRepository).existsOverlappingBooking(
				venueId, LocalDate.parse("2026-01-02"),
				com.venuelookup.bookings.entity.BookingStatus.ACCEPTED,
				LocalTime.parse("16:00"), LocalTime.parse("18:00"));
	}

	@Test
	void rejectsAnIdenticalPendingRequestBeforeCheckingCustomerLimit() {
		UUID customerId = UUID.randomUUID();
		UUID venueId = UUID.randomUUID();
		when(venueBookingFacade.findBookingInfo(venueId)).thenReturn(Optional.of(approvedVenue(venueId)));
		when(bookingRepository.existsOverlappingBooking(
				venueId, LocalDate.parse("2026-01-02"),
				com.venuelookup.bookings.entity.BookingStatus.ACCEPTED,
				LocalTime.parse("16:00"), LocalTime.parse("18:00"))).thenReturn(false);
		when(bookingRepository.existsByCustomer_IdAndVenue_IdAndBookingDateAndStartTimeAndEndTimeAndStatus(
				customerId, venueId, LocalDate.parse("2026-01-02"),
				LocalTime.parse("16:00"), LocalTime.parse("18:00"),
				com.venuelookup.bookings.entity.BookingStatus.PENDING)).thenReturn(true);

		BookingConflictException exception = assertThrows(
				BookingConflictException.class,
				() -> service().submit(customerId, request(venueId, "2026-01-02", "16:00", "18:00")));

		assertEquals("duplicate_request", exception.getCode());
		verify(bookingRepository, org.mockito.Mockito.never())
				.countByCustomer_IdAndStatus(customerId, com.venuelookup.bookings.entity.BookingStatus.PENDING);
	}

	@Test
	void capsCustomerAtTenOpenPendingRequests() {
		UUID customerId = UUID.randomUUID();
		UUID venueId = UUID.randomUUID();
		when(venueBookingFacade.findBookingInfo(venueId)).thenReturn(Optional.of(approvedVenue(venueId)));
		when(bookingRepository.existsOverlappingBooking(
				venueId, LocalDate.parse("2026-01-02"),
				com.venuelookup.bookings.entity.BookingStatus.ACCEPTED,
				LocalTime.parse("16:00"), LocalTime.parse("18:00"))).thenReturn(false);
		when(bookingRepository.existsByCustomer_IdAndVenue_IdAndBookingDateAndStartTimeAndEndTimeAndStatus(
				customerId, venueId, LocalDate.parse("2026-01-02"),
				LocalTime.parse("16:00"), LocalTime.parse("18:00"),
				com.venuelookup.bookings.entity.BookingStatus.PENDING)).thenReturn(false);
		when(bookingRepository.countByCustomer_IdAndStatus(
				customerId, com.venuelookup.bookings.entity.BookingStatus.PENDING)).thenReturn(10L);

		BookingConflictException exception = assertThrows(
				BookingConflictException.class,
				() -> service().submit(customerId, request(venueId, "2026-01-02", "16:00", "18:00")));

		assertEquals("pending_request_limit", exception.getCode());
	}

	private BookingService service() {
		return service(
				Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneId.of("UTC")),
				ZoneId.of("America/Chicago"));
	}

	private BookingService service(Clock clock, ZoneId bookingZone) {
		return new BookingService(
				bookingRepository,
				userAccountService,
				venueBookingFacade,
				clock,
				bookingZone);
	}

	private BookingSubmissionRequest request(UUID venueId, String date, String start, String end) {
		return new BookingSubmissionRequest(venueId, date, start, end, 20, "Birthday", "");
	}

	private VenueBookingInfo approvedVenue(UUID venueId) {
		return new VenueBookingInfo(
				null,
				venueId,
				"Test venue",
				true,
				50,
				Set.of("Birthday"),
				new BigDecimal("100"),
				PricingUnit.HOUR,
				new BigDecimal("10"),
				UUID.randomUUID(),
				"Test Venue Co.");
	}
}
