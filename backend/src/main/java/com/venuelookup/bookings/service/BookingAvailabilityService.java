package com.venuelookup.bookings.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.venuelookup.bookings.dto.BookingAvailabilityResponse;
import com.venuelookup.bookings.entity.BookingStatus;
import com.venuelookup.bookings.repository.BookingRequestRepository;
import com.venuelookup.venues.service.VenueBookingFacade;
import com.venuelookup.venues.service.VenueNotFoundException;

@Service
public class BookingAvailabilityService {

	private final BookingRequestRepository bookingRepository;
	private final VenueBookingFacade venueBookingFacade;

	public BookingAvailabilityService(
			BookingRequestRepository bookingRepository,
			VenueBookingFacade venueBookingFacade) {
		this.bookingRepository = bookingRepository;
		this.venueBookingFacade = venueBookingFacade;
	}

	public BookingAvailabilityResponse availability(UUID venueId, LocalDate from, LocalDate to) {
		if (from == null || to == null || to.isBefore(from)
				|| ChronoUnit.DAYS.between(from, to) > 30) {
			throw new BookingInputException(
					"to", "invalid_date_range", "Provide a date range of at most 31 calendar days");
		}
		if (venueBookingFacade.findBookingInfo(venueId)
				.filter(info -> info.approved())
				.isEmpty()) {
			throw new VenueNotFoundException();
		}
		List<BookingAvailabilityResponse.BlockedTimeRange> blocked = bookingRepository
				.findAllByVenue_IdAndStatusAndBookingDateBetweenOrderByBookingDateAscStartTimeAsc(
						venueId, BookingStatus.ACCEPTED, from, to)
				.stream()
				.map(booking -> new BookingAvailabilityResponse.BlockedTimeRange(
						booking.getBookingDate(), booking.getStartTime(), booking.getEndTime()))
				.toList();
		return new BookingAvailabilityResponse(from, to, blocked);
	}
}
