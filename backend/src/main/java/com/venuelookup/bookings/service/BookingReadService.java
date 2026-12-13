package com.venuelookup.bookings.service;

import java.util.List;
import java.util.UUID;

import jakarta.transaction.Transactional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import com.venuelookup.bookings.dto.BookingResponse;
import com.venuelookup.bookings.entity.BookingRequest;
import com.venuelookup.bookings.entity.BookingStatus;
import com.venuelookup.bookings.repository.BookingRequestRepository;
import com.venuelookup.users.entity.User;
import com.venuelookup.users.service.UserAccountService;
import com.venuelookup.venues.dto.PageEnvelope;
import com.venuelookup.venues.service.VenueBookingFacade;

@Service
public class BookingReadService {

	private static final int MAX_PAGE_SIZE = 50;

	private final BookingRequestRepository bookingRepository;
	private final BookingService bookingService;
	private final UserAccountService userAccountService;
	private final VenueBookingFacade venueBookingFacade;

	public BookingReadService(
			BookingRequestRepository bookingRepository,
			BookingService bookingService,
			UserAccountService userAccountService,
			VenueBookingFacade venueBookingFacade) {
		this.bookingRepository = bookingRepository;
		this.bookingService = bookingService;
		this.userAccountService = userAccountService;
		this.venueBookingFacade = venueBookingFacade;
	}

	@Transactional
	public PageEnvelope<BookingResponse> mine(UUID customerId, BookingStatus status, int page, int size) {
		validatePage(page, size);
		Pageable request = pageable(page, size);
		Page<BookingRequest> results = status == null
				? bookingRepository.findAllByCustomer_Id(customerId, request)
				: bookingRepository.findAllByCustomer_IdAndStatus(customerId, status, request);
		return envelope(results, customerId);
	}

	@Transactional
	public PageEnvelope<BookingResponse> owner(
			UUID ownerId, BookingStatus status, UUID venueId, int page, int size) {
		validatePage(page, size);
		Page<BookingRequest> results = bookingRepository.findOwnerBookings(
				ownerId, status, venueId, pageable(page, size));
		return envelope(results, ownerId);
	}

	@Transactional
	public PageEnvelope<BookingResponse> admin(UUID adminId, BookingStatus status, int page, int size) {
		validatePage(page, size);
		Page<BookingRequest> results = bookingRepository.findAdminBookings(
				status, pageable(page, size));
		return envelope(results, adminId);
	}

	@Transactional
	public BookingResponse detail(UUID bookingId, UUID viewerId) {
		BookingRequest booking = bookingRepository.findById(bookingId)
				.orElseThrow(BookingNotFoundException::new);
		User viewer = userAccountService.requireById(viewerId);
		boolean allowed = switch (viewer.getRole()) {
			case ADMIN -> true;
			case CUSTOMER -> booking.getCustomer().getId().equals(viewerId);
			case OWNER -> venueBookingFacade.isOwnedBy(booking.getVenue().getId(), viewerId);
		};
		if (!allowed) {
			throw new BookingNotFoundException();
		}
		return bookingService.responses(List.of(booking), viewerId).getFirst();
	}

	private PageEnvelope<BookingResponse> envelope(Page<BookingRequest> page, UUID viewerId) {
		List<BookingResponse> content = bookingService.responses(page.getContent(), viewerId);
		return new PageEnvelope<>(
				content,
				page.getNumber(),
				page.getSize(),
				page.getTotalElements(),
				page.getTotalPages(),
				page.hasNext());
	}

	private void validatePage(int page, int size) {
		if (page < 0) {
			throw new BookingInputException("page", "invalid_value", "Page must be zero or greater");
		}
		if (size < 1 || size > MAX_PAGE_SIZE) {
			throw new BookingInputException("size", "invalid_value", "Page size must be between 1 and 50");
		}
	}

	private Pageable pageable(int page, int size) {
		return PageRequest.of(
				page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
	}
}
