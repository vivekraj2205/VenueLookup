package com.venuelookup.bookings.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.regex.Pattern;

import jakarta.transaction.Transactional;

import org.springframework.stereotype.Service;

import com.venuelookup.bookings.dto.BookingResponse;
import com.venuelookup.bookings.dto.BookingSubmissionRequest;
import com.venuelookup.bookings.entity.BookingRequest;
import com.venuelookup.bookings.entity.BookingStatus;
import com.venuelookup.bookings.repository.BookingRequestRepository;
import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.service.UserAccountService;
import com.venuelookup.venues.entity.VenueEventType;
import com.venuelookup.venues.pricing.PricingCalculator;
import com.venuelookup.venues.pricing.PricingEstimate;
import com.venuelookup.venues.service.VenueBookingFacade;
import com.venuelookup.venues.service.VenueBookingInfo;

@Service
public class BookingService {

	private static final Pattern DATE_PATTERN = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
	private static final Pattern TIME_PATTERN = Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");
	private static final char[] REFERENCE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();
	private static final SecureRandom RANDOM = new SecureRandom();

	private final BookingRequestRepository bookingRepository;
	private final UserAccountService userAccountService;
	private final VenueBookingFacade venueBookingFacade;
	private final Clock clock;
	private final ZoneId bookingZone;

	public BookingService(
			BookingRequestRepository bookingRepository,
			UserAccountService userAccountService,
			VenueBookingFacade venueBookingFacade,
			Clock bookingClock,
			ZoneId bookingZone) {
		this.bookingRepository = bookingRepository;
		this.userAccountService = userAccountService;
		this.venueBookingFacade = venueBookingFacade;
		this.clock = bookingClock;
		this.bookingZone = bookingZone;
	}

	@Transactional
	public BookingResponse submit(UUID customerId, BookingSubmissionRequest request) {
		VenueBookingInfo venue = venueBookingFacade.findBookingInfo(request.venueId())
				.filter(VenueBookingInfo::approved)
				.orElseThrow(() -> new BookingInputException(
						"venueId", "venue_not_bookable", "This venue is not currently bookable"));

		LocalDate date = parseDate(request.date());
		LocalDate today = LocalDate.ofInstant(clock.instant(), bookingZone);
		if (date.isBefore(today)) {
			throw new BookingInputException("date", "invalid_date", "Choose a date that is today or later");
		}

		LocalTime start = parseTime(request.start(), "start");
		LocalTime end = parseTime(request.end(), "end");
		if (!end.isAfter(start)) {
			throw new BookingInputException("end", "invalid_time_range", "End time must be after start time");
		}

		if (request.guests() == null || request.guests() < 1 || request.guests() > venue.capacity()) {
			throw new BookingInputException(
					"guests", "capacity_exceeded", "Guest count must be between 1 and " + venue.capacity());
		}

		VenueEventType eventType = parseEvent(request.event());
		if (!venue.eventTypes().contains(eventType.label())) {
			throw new BookingInputException(
					"event", "event_not_supported", "This venue does not support the requested event type");
		}

		String message = request.message() == null ? "" : request.message().trim();
		if (message.length() > 2000) {
			throw new BookingInputException("message", "invalid_value", "Message must be at most 2000 characters");
		}
		if (bookingRepository.existsOverlappingBooking(
				venue.venueId(), date, BookingStatus.ACCEPTED, start, end)) {
			throw slotUnavailable();
		}
		if (bookingRepository.existsByCustomer_IdAndVenue_IdAndBookingDateAndStartTimeAndEndTimeAndStatus(
				customerId, venue.venueId(), date, start, end, BookingStatus.PENDING)) {
			throw new BookingConflictException(
					"date", "duplicate_request", "You already have an identical pending request");
		}
		if (bookingRepository.countByCustomer_IdAndStatus(customerId, BookingStatus.PENDING) >= 10) {
			throw new BookingConflictException(
					"customer", "pending_request_limit", "You already have 10 pending booking requests");
		}

		User customer = userAccountService.requireById(customerId);
		long durationMinutes = Duration.between(start, end).toMinutes();
		BigDecimal durationHours = BigDecimal.valueOf(durationMinutes)
				.divide(BigDecimal.valueOf(60), 10, RoundingMode.HALF_UP);
		PricingEstimate estimate = PricingCalculator.estimate(
				venue.price(), venue.pricingUnit(), venue.discountPercent(), durationHours);
		BookingRequest booking = new BookingRequest(
				venue.venue(),
				customer,
				newReference(),
				eventType.label(),
				date,
				start,
				end,
				request.guests(),
				estimate.total(),
				PricingCalculator.estimateDeposit(estimate.total()),
				message);
		BookingRequest saved = bookingRepository.saveAndFlush(booking);
		return new BookingResponse(
				saved.getId(),
				saved.getReference(),
				venue.venueId(),
				venue.name(),
				saved.getBookingDate(),
				saved.getStartTime(),
				saved.getEndTime(),
				saved.getGuestCount(),
				saved.getEventType(),
				saved.getStatus(),
				saved.getEstimatedTotal(),
				saved.getEstimatedDeposit(),
				saved.getRequestMessage(),
				saved.getCreatedAt(),
				null,
				null,
				false,
				null,
				venue.ownerBusinessName());
	}

	@Transactional
	public BookingResponse response(UUID bookingId, UUID viewerId) {
		BookingRequest booking = bookingRepository.findById(bookingId)
				.orElseThrow(BookingNotFoundException::new);
		return mapResponses(List.of(booking), viewerId).getFirst();
	}

	@Transactional
	public List<BookingResponse> responses(List<BookingRequest> bookings, UUID viewerId) {
		return mapResponses(bookings, viewerId);
	}

	private List<BookingResponse> mapResponses(List<BookingRequest> bookings, UUID viewerId) {
		User viewer = userAccountService.requireById(viewerId);
		Set<UUID> venueIds = bookings.stream()
				.map(booking -> booking.getVenue().getId())
				.collect(Collectors.toSet());
		Map<UUID, VenueBookingInfo> venues = venueBookingFacade.findBookingInfos(venueIds);
		boolean ownerOrAdmin = viewer.getRole() == UserRole.OWNER || viewer.getRole() == UserRole.ADMIN;
		Set<UUID> conflictingIds = viewer.getRole() == UserRole.OWNER && !bookings.isEmpty()
				? Set.copyOf(bookingRepository.findIdsWithAcceptedOverlap(
						bookings.stream().map(BookingRequest::getId).toList(),
						BookingStatus.PENDING,
						BookingStatus.ACCEPTED))
				: Set.of();
		return bookings.stream().map(booking -> {
			UUID venueId = booking.getVenue().getId();
			VenueBookingInfo venue = venues.get(venueId);
			if (venue == null) {
				throw new BookingInputException(
						"venueId", "venue_not_bookable", "This venue is not currently available");
			}
			BookingResponse.CustomerSummary customer = ownerOrAdmin
					? new BookingResponse.CustomerSummary(
							booking.getCustomer().getId(),
							booking.getCustomer().getDisplayName(),
							booking.getCustomer().getEmail())
					: null;
			return new BookingResponse(
					booking.getId(),
					booking.getReference(),
					venueId,
					venue.name(),
					booking.getBookingDate(),
					booking.getStartTime(),
					booking.getEndTime(),
					booking.getGuestCount(),
					booking.getEventType(),
					booking.getStatus(),
					booking.getEstimatedTotal(),
					booking.getEstimatedDeposit(),
					booking.getRequestMessage(),
					booking.getCreatedAt(),
					booking.getDecidedAt(),
					booking.getDecisionReason(),
					conflictingIds.contains(booking.getId()),
					customer,
					viewer.getRole() == UserRole.CUSTOMER ? venue.ownerBusinessName() : null);
		}).toList();
	}

	private LocalDate parseDate(String value) {
		if (value == null || !DATE_PATTERN.matcher(value).matches()) {
			throw new BookingInputException("date", "invalid_date", "Enter a valid calendar date");
		}
		try {
			return LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE);
		}
		catch (DateTimeParseException exception) {
			throw new BookingInputException("date", "invalid_date", "Enter a valid calendar date");
		}
	}

	private LocalTime parseTime(String value, String field) {
		if (value == null || !TIME_PATTERN.matcher(value).matches()) {
			throw new BookingInputException(field, "invalid_time_range", "Enter a valid HH:mm time");
		}
		return LocalTime.parse(value);
	}

	private VenueEventType parseEvent(String value) {
		try {
			return VenueEventType.fromLabel(value);
		}
		catch (IllegalArgumentException | NullPointerException exception) {
			throw new BookingInputException("event", "event_not_supported", "Choose a supported event type");
		}
	}

	private String newReference() {
		for (int attempt = 0; attempt < 5; attempt++) {
			StringBuilder reference = new StringBuilder("VL-");
			for (int index = 0; index < 8; index++) {
				reference.append(REFERENCE_ALPHABET[RANDOM.nextInt(REFERENCE_ALPHABET.length)]);
			}
			String candidate = reference.toString();
			if (!bookingRepository.existsByReference(candidate)) {
				return candidate;
			}
		}
		throw new IllegalStateException("Could not allocate a unique booking reference");
	}

	static BookingConflictException slotUnavailable() {
		return new BookingConflictException(
				"date", "slot_unavailable", "The requested time overlaps an accepted booking");
	}
}
