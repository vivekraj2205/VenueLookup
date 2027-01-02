package com.venuelookup.bookings.service;

import java.sql.SQLException;
import java.time.Clock;
import java.util.UUID;

import jakarta.transaction.Transactional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import com.venuelookup.bookings.entity.BookingEvent;
import com.venuelookup.bookings.entity.BookingRequest;
import com.venuelookup.bookings.entity.BookingStatus;
import com.venuelookup.bookings.repository.BookingEventRepository;
import com.venuelookup.bookings.repository.BookingRequestRepository;
import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.service.UserAccountService;
import com.venuelookup.venues.service.VenueBookingFacade;

@Service
public class BookingDecisionService {

	private final BookingRequestRepository bookingRepository;
	private final BookingEventRepository bookingEventRepository;
	private final UserAccountService userAccountService;
	private final VenueBookingFacade venueBookingFacade;
	private final Clock clock;

	public BookingDecisionService(
			BookingRequestRepository bookingRepository,
			BookingEventRepository bookingEventRepository,
			UserAccountService userAccountService,
			VenueBookingFacade venueBookingFacade,
			Clock clock) {
		this.bookingRepository = bookingRepository;
		this.bookingEventRepository = bookingEventRepository;
		this.userAccountService = userAccountService;
		this.venueBookingFacade = venueBookingFacade;
		this.clock = clock;
	}

	@Transactional
	public BookingRequest decide(UUID actorId, UUID bookingId, BookingStatus target, String reason) {
		if (reason != null && reason.length() > 500) {
			throw new BookingInputException("reason", "invalid_value", "Reason must be at most 500 characters");
		}
		User actor = userAccountService.requireById(actorId);
		UUID venueId = bookingRepository.findVenueIdForDecision(bookingId)
				.orElseThrow(BookingNotFoundException::new);
		// Concurrent accepts can otherwise deadlock inside PostgreSQL's
		// exclusion index (40P01), even though it prevents double booking.
		// Serialize legacy decisions for this venue before loading state.
		// The database exclusion constraint remains the final overlap guard.
		if (!venueBookingFacade.lockForDecision(venueId)) {
			throw new BookingNotFoundException();
		}
		BookingRequest booking = bookingRepository.findById(bookingId)
				.orElseThrow(BookingNotFoundException::new);
		requireAuthorizedActor(booking, actor, target);
		BookingStatus previousStatus = booking.getStatus();
		try {
			booking.transitionTo(target, actor.getRole(), actor, reason, clock.instant());
		}
		catch (IllegalStateException exception) {
			throw new BookingDecisionConflictException("The booking cannot transition from its current status");
		}

		if (target == BookingStatus.ACCEPTED) {
			try {
				bookingRepository.saveAndFlush(booking);
			}
			catch (DataIntegrityViolationException exception) {
				if (isExclusionViolation(exception)) {
					throw BookingService.slotUnavailable();
				}
				throw exception;
			}
		}
		else {
			bookingRepository.save(booking);
		}

		bookingEventRepository.save(new BookingEvent(
				booking, actor, previousStatus, target, reason));
		return booking;
	}

	private void requireAuthorizedActor(BookingRequest booking, User actor, BookingStatus target) {
		UserRole role = actor.getRole();
		boolean allowed = switch (target) {
			case ACCEPTED, REJECTED -> role == UserRole.ADMIN
					|| role == UserRole.OWNER && venueBookingFacade.isOwnedBy(
							booking.getVenue().getId(), actor.getId());
			case CANCELLED -> role == UserRole.ADMIN
					|| role == UserRole.CUSTOMER && booking.getCustomer().getId().equals(actor.getId());
			case COMPLETED -> role == UserRole.ADMIN;
			case PENDING -> false;
		};
		if (!allowed) {
			throw new BookingNotFoundException();
		}
	}

	private boolean isExclusionViolation(Throwable exception) {
		for (Throwable current = exception; current != null; current = current.getCause()) {
			if (current instanceof SQLException sqlException && "23P01".equals(sqlException.getSQLState())) {
				return true;
			}
		}
		return false;
	}
}
