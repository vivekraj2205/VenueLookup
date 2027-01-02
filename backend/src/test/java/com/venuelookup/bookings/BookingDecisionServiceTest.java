package com.venuelookup.bookings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import com.venuelookup.bookings.entity.BookingEvent;
import com.venuelookup.bookings.entity.BookingRequest;
import com.venuelookup.bookings.entity.BookingStatus;
import com.venuelookup.bookings.repository.BookingEventRepository;
import com.venuelookup.bookings.repository.BookingRequestRepository;
import com.venuelookup.bookings.service.BookingConflictException;
import com.venuelookup.bookings.service.BookingDecisionService;
import com.venuelookup.bookings.service.BookingNotFoundException;
import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.service.UserAccountService;
import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.service.VenueBookingFacade;

@ExtendWith(MockitoExtension.class)
class BookingDecisionServiceTest {

	@Mock
	private BookingRequestRepository bookingRepository;

	@Mock
	private BookingEventRepository bookingEventRepository;

	@Mock
	private UserAccountService userAccountService;

	@Mock
	private VenueBookingFacade venueBookingFacade;

	private final UUID bookingId = UUID.randomUUID();
	private final UUID ownerId = UUID.randomUUID();
	private final UUID venueId = UUID.randomUUID();
	private BookingRequest booking;
	private User owner;
	private BookingDecisionService bookingDecisionService;

	@BeforeEach
	void setUp() {
		Venue venue = org.mockito.Mockito.mock(Venue.class);
		when(venue.getId()).thenReturn(venueId);
		User customer = org.mockito.Mockito.mock(User.class);
		booking = new BookingRequest(
				venue, customer, "VL-TEST1234", "Birthday",
				LocalDate.parse("2026-01-02"), LocalTime.parse("16:00"), LocalTime.parse("18:00"),
				10, new BigDecimal("200"), new BigDecimal("50"), "");
		owner = org.mockito.Mockito.mock(User.class);
		when(owner.getId()).thenReturn(ownerId);
		when(owner.getRole()).thenReturn(UserRole.OWNER);
		bookingDecisionService = new BookingDecisionService(
				bookingRepository,
				bookingEventRepository,
				userAccountService,
				venueBookingFacade,
				Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC));
	}

	@Test
	void ownerAcceptancePersistsStatusAndAuditEvent() {
		when(bookingRepository.findVenueIdForDecision(bookingId)).thenReturn(Optional.of(venueId));
		when(venueBookingFacade.lockForDecision(venueId)).thenReturn(true);
		when(bookingRepository.findById(bookingId)).thenReturn(Optional.of(booking));
		when(userAccountService.requireById(ownerId)).thenReturn(owner);
		when(venueBookingFacade.isOwnedBy(venueId, ownerId)).thenReturn(true);

		BookingRequest decided = bookingDecisionService.decide(
				ownerId, bookingId, BookingStatus.ACCEPTED, "Confirmed");

		assertEquals(BookingStatus.ACCEPTED, decided.getStatus());
		assertEquals("Confirmed", decided.getDecisionReason());
		assertEquals(Instant.parse("2026-01-01T12:00:00Z"), decided.getDecidedAt());
		var ordered = inOrder(bookingRepository, venueBookingFacade, bookingEventRepository);
		ordered.verify(bookingRepository).findVenueIdForDecision(bookingId);
		ordered.verify(venueBookingFacade).lockForDecision(venueId);
		ordered.verify(bookingRepository).findById(bookingId);
		ordered.verify(bookingRepository).saveAndFlush(booking);
		ordered.verify(bookingEventRepository).save(any(BookingEvent.class));
	}

	@Test
	void ownerCannotDecideAnotherOwnersBooking() {
		when(bookingRepository.findVenueIdForDecision(bookingId)).thenReturn(Optional.of(venueId));
		when(venueBookingFacade.lockForDecision(venueId)).thenReturn(true);
		when(bookingRepository.findById(bookingId)).thenReturn(Optional.of(booking));
		when(userAccountService.requireById(ownerId)).thenReturn(owner);
		when(venueBookingFacade.isOwnedBy(venueId, ownerId)).thenReturn(false);

		assertThrows(
				BookingNotFoundException.class,
				() -> bookingDecisionService.decide(ownerId, bookingId, BookingStatus.REJECTED, null));

		verify(bookingEventRepository, never()).save(any(BookingEvent.class));
	}

	@Test
	void exclusionViolationMapsToSlotUnavailableAndDoesNotWriteAudit() {
		when(bookingRepository.findVenueIdForDecision(bookingId)).thenReturn(Optional.of(venueId));
		when(venueBookingFacade.lockForDecision(venueId)).thenReturn(true);
		when(bookingRepository.findById(bookingId)).thenReturn(Optional.of(booking));
		when(userAccountService.requireById(ownerId)).thenReturn(owner);
		when(venueBookingFacade.isOwnedBy(venueId, ownerId)).thenReturn(true);
		when(bookingRepository.saveAndFlush(booking)).thenThrow(
				new DataIntegrityViolationException("overlap", new SQLException("overlap", "23P01")));

		BookingConflictException exception = assertThrows(
				BookingConflictException.class,
				() -> bookingDecisionService.decide(ownerId, bookingId, BookingStatus.ACCEPTED, null));

		assertEquals("slot_unavailable", exception.getCode());
		verify(bookingEventRepository, never()).save(any(BookingEvent.class));
	}
}
