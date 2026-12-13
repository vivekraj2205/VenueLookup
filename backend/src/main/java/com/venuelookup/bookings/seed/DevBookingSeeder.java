package com.venuelookup.bookings.seed;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import jakarta.transaction.Transactional;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.venuelookup.bookings.entity.BookingEvent;
import com.venuelookup.bookings.entity.BookingRequest;
import com.venuelookup.bookings.entity.BookingStatus;
import com.venuelookup.bookings.repository.BookingEventRepository;
import com.venuelookup.bookings.repository.BookingRequestRepository;
import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.service.UserAccountService;
import com.venuelookup.venues.pricing.PricingCalculator;
import com.venuelookup.venues.pricing.PricingEstimate;
import com.venuelookup.venues.service.VenueBookingFacade;
import com.venuelookup.venues.service.VenueBookingInfo;

@Component
@Profile("dev")
@Order(2)
public class DevBookingSeeder implements ApplicationRunner {

	private static final List<SeedBooking> BOOKINGS = List.of(
			new SeedBooking(
					"VL-2841",
					"Juniper & Stone",
					"2207 E Cesar Chavez St, Austin, TX",
					"alex@demo.com",
					"Alex Morgan",
					"2026-12-12",
					"16:00",
					"20:00",
					42,
					"Birthday",
					BookingStatus.PENDING,
					"We are planning a relaxed milestone birthday dinner. Is the patio available?"),
			new SeedBooking(
					"VL-1936",
					"The Glasshouse on 5th",
					"501 W 5th St, Austin, TX",
					"jamie@demo.com",
					"Jamie Rivera",
					"2026-11-18",
					"17:00",
					"22:00",
					60,
					"Corporate Event",
					BookingStatus.ACCEPTED,
					"Team dinner and end-of-year celebration."));

	private final UserAccountService userAccountService;
	private final VenueBookingFacade venueBookingFacade;
	private final BookingRequestRepository bookingRepository;
	private final BookingEventRepository bookingEventRepository;
	private final Clock clock;

	public DevBookingSeeder(
			UserAccountService userAccountService,
			VenueBookingFacade venueBookingFacade,
			BookingRequestRepository bookingRepository,
			BookingEventRepository bookingEventRepository,
			Clock clock) {
		this.userAccountService = userAccountService;
		this.venueBookingFacade = venueBookingFacade;
		this.bookingRepository = bookingRepository;
		this.bookingEventRepository = bookingEventRepository;
		this.clock = clock;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments arguments) {
		User admin = userAccountService.ensureDevelopmentAccount(
				"dev-admin@venuelookup.invalid", "VenueLookup Development Admin", null, UserRole.ADMIN);
		for (SeedBooking seed : BOOKINGS) {
			if (bookingRepository.existsByReference(seed.reference())) {
				continue;
			}
			VenueBookingInfo venue = venueBookingFacade.findBookingInfo(seed.venueName(), seed.venueAddress())
					.filter(VenueBookingInfo::approved)
					.orElseThrow(() -> new IllegalStateException(
							"Development booking references a missing or unapproved venue"));
			User customer = userAccountService.ensureDevelopmentAccount(
					seed.customerEmail(), seed.customerName(), null, UserRole.CUSTOMER);
			LocalDate date = LocalDate.parse(seed.date());
			LocalTime start = LocalTime.parse(seed.start());
			LocalTime end = LocalTime.parse(seed.end());
			BigDecimal durationHours = BigDecimal.valueOf(Duration.between(start, end).toMinutes())
					.divide(BigDecimal.valueOf(60), 10, RoundingMode.HALF_UP);
			PricingEstimate estimate = PricingCalculator.estimate(
					venue.price(), venue.pricingUnit(), venue.discountPercent(), durationHours);
			BookingRequest booking = bookingRepository.saveAndFlush(new BookingRequest(
					venue.venue(),
					customer,
					seed.reference(),
					seed.event(),
					date,
					start,
					end,
					seed.guests(),
					estimate.total(),
					PricingCalculator.estimateDeposit(estimate.total()),
					seed.message()));
			if (seed.status() == BookingStatus.ACCEPTED) {
				booking.transitionTo(seed.status(), UserRole.ADMIN, admin, null, clock.instant());
				bookingRepository.saveAndFlush(booking);
				bookingEventRepository.save(new BookingEvent(
						booking, admin, BookingStatus.PENDING, seed.status(), null));
			}
		}
	}

	private record SeedBooking(
			String reference,
			String venueName,
			String venueAddress,
			String customerEmail,
			String customerName,
			String date,
			String start,
			String end,
			int guests,
			String event,
			BookingStatus status,
			String message) {
	}
}
