package com.venuelookup.venues.seed;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import jakarta.transaction.Transactional;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.entity.VenueOwnerProfile;
import com.venuelookup.users.service.OwnerProfileService;
import com.venuelookup.users.service.UserAccountService;
import com.venuelookup.venues.entity.PricingUnit;
import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.entity.VenueAmenity;
import com.venuelookup.venues.entity.VenueEventType;
import com.venuelookup.venues.entity.VenueImage;
import com.venuelookup.venues.entity.VenueModerationEvent;
import com.venuelookup.venues.entity.VenueStatus;
import com.venuelookup.venues.repository.VenueAmenityRepository;
import com.venuelookup.venues.repository.VenueImageRepository;
import com.venuelookup.venues.repository.VenueModerationEventRepository;
import com.venuelookup.venues.repository.VenueRepository;

@Component
@Profile("dev")
@Order(1)
public class DevVenueSeeder implements ApplicationRunner {

	private static final String SEEDED_REJECTION_REASON =
			"Development example retained to demonstrate a rejected listing.";

	private static final List<SeedVenue> VENUES = List.of(
			new SeedVenue("owner-1", "The Glasshouse on 5th", "Austin", "501 W 5th St, Austin, TX",
					"Modern loft", "180.00", PricingUnit.HOUR, 80, true, true, "10.00",
					"photo-1519167758481-83f550bb49b3", VenueStatus.APPROVED,
					List.of("Parking", "Kitchen", "Wi-Fi", "Air conditioning", "Tables & chairs", "Wheelchair access"),
					"Sunlit, design-forward loft in the heart of downtown Austin. A flexible open floor plan, thoughtful furnishings and a fully equipped kitchen make hosting effortless."),
			new SeedVenue("owner-1", "Willow Creek Garden", "Austin", "1420 River Bend Rd, Austin, TX",
					"Garden", "1250.00", PricingUnit.DAY, 120, false, true, "0.00",
					"photo-1519225421980-715cb0215aed", VenueStatus.APPROVED,
					List.of("Parking", "Kitchen", "Outdoor space", "Tables & chairs", "Pet friendly"),
					"A tucked-away garden escape with oak-shaded lawns and a charming glass conservatory. A lovely setting for intimate celebrations and ceremonies."),
			new SeedVenue("owner-2", "Juniper & Stone", "Austin", "2207 E Cesar Chavez St, Austin, TX",
					"Event studio", "145.00", PricingUnit.HOUR, 65, true, true, "0.00",
					"photo-1511795409834-ef04bbd61622", VenueStatus.APPROVED,
					List.of("Parking", "Kitchen", "Wi-Fi", "Air conditioning", "Tables & chairs", "Sound system"),
					"A warm, textured event studio with an easy indoor-outdoor flow, a chef-ready kitchen and beautiful natural light."),
			new SeedVenue("owner-3", "The Harper House", "Austin", "1711 S Congress Ave, Austin, TX",
					"Historic home", "160.00", PricingUnit.HOUR, 45, true, true, "0.00",
					"photo-1511895426328-dc8714191300", VenueStatus.APPROVED,
					List.of("Parking", "Kitchen", "Outdoor space", "Pet friendly", "Air conditioning"),
					"An inviting historic home with a leafy courtyard, original details and room for the kind of gathering that feels like you."),
			new SeedVenue("owner-2", "Eastside Social Club", "Austin", "1101 E 6th St, Austin, TX",
					"Rooftop", "210.00", PricingUnit.HOUR, 100, false, true, "0.00",
					"photo-1519671482749-fd09be7ccebf", VenueStatus.APPROVED,
					List.of("Parking", "Wi-Fi", "Outdoor space", "Sound system", "Tables & chairs"),
					"A lively rooftop hideaway with skyline views, flexible lounge seating and an easy-to-love East Austin address."),
			new SeedVenue("owner-3", "Bluebird Barn", "Dripping Springs", "890 Ranch Road 12, Dripping Springs, TX",
					"Barn", "1950.00", PricingUnit.DAY, 180, true, true, "0.00",
					"photo-1478146896981-b80fe463b330", VenueStatus.APPROVED,
					List.of("Parking", "Kitchen", "Outdoor space", "Tables & chairs", "Pet friendly"),
					"A relaxed Hill Country barn surrounded by live oaks and open sky. The restored timber interior is ready for long-table dinners and joyful dance floors."),
			new SeedVenue("owner-2", "Casa Sol Courtyard", "San Antonio", "302 Madison St, San Antonio, TX",
					"Courtyard", "115.00", PricingUnit.HOUR, 55, true, true, "0.00",
					"photo-1507504031003-b417219a0fde", VenueStatus.APPROVED,
					List.of("Parking", "Kitchen", "Outdoor space", "Tables & chairs", "Wheelchair access"),
					"A colorful, private courtyard in the heart of downtown with a shaded patio, string lights and a beautifully restored indoor salon."),
			new SeedVenue("owner-1", "The Marigold Ballroom", "Dallas", "4212 McKinney Ave, Dallas, TX",
					"Ballroom", "240.00", PricingUnit.HOUR, 220, true, true, "0.00",
					"photo-1464366400600-7168b8af9bc3", VenueStatus.APPROVED,
					List.of("Parking", "Kitchen", "Wi-Fi", "Air conditioning", "Tables & chairs", "Wheelchair access"),
					"A polished, light-filled ballroom with warm brass details, dedicated prep space and plenty of room to celebrate."),
			new SeedVenue("owner-3", "Daybreak Creative Studio", "Houston", "701 Summer St, Houston, TX",
					"Creative studio", "95.00", PricingUnit.HOUR, 35, true, true, "0.00",
					"photo-1497366754035-f200968a6e72", VenueStatus.APPROVED,
					List.of("Parking", "Wi-Fi", "Air conditioning", "Kitchen", "Wheelchair access"),
					"A bright, adaptable creative space for workshops, team days, intimate dinners and all the in-between ideas."),
			new SeedVenue("owner-1", "Lake Travis Lookout", "Austin", "2400 Lakeshore Dr, Austin, TX",
					"Lake house", "1650.00", PricingUnit.DAY, 70, true, true, "0.00",
					"photo-1500530855697-b586d89ba3ee", VenueStatus.APPROVED,
					List.of("Parking", "Kitchen", "Outdoor space", "Pool", "Tables & chairs"),
					"A laid-back lakefront home with sweeping water views, a generous deck and a private pool for sun-soaked gatherings."),
			new SeedVenue("owner-2", "Foundry No. 8", "Dallas", "800 Industrial Blvd, Dallas, TX",
					"Industrial loft", "175.00", PricingUnit.HOUR, 90, true, false, "0.00",
					"photo-1497366811353-6870744d04b2", VenueStatus.APPROVED,
					List.of("Parking", "Wi-Fi", "Air conditioning", "Sound system", "Tables & chairs"),
					"A character-rich warehouse space with exposed brick, high ceilings and an open floor plan for big ideas."),
			new SeedVenue("owner-3", "Magnolia Estate", "Fredericksburg", "1142 Wine Country Rd, Fredericksburg, TX",
					"Estate", "2800.00", PricingUnit.DAY, 160, true, true, "0.00",
					"photo-1519167758481-83f550bb49b3", VenueStatus.APPROVED,
					List.of("Parking", "Kitchen", "Outdoor space", "Pool", "Pet friendly"),
					"A peaceful country estate with an expansive lawn, mature magnolias and a beautifully restored gathering house."),
			new SeedVenue("owner-3", "Cedar & Sage Studio", "Austin", "5600 Burnet Rd, Austin, TX",
					"Event studio", "120.00", PricingUnit.HOUR, 50, true, false, "0.00",
					"photo-1511795409834-ef04bbd61622", VenueStatus.PENDING,
					List.of("Parking", "Kitchen", "Wi-Fi", "Tables & chairs"),
					"A new neighborhood studio with warm wood details and a flexible layout for life’s smaller celebrations."),
			new SeedVenue("owner-2", "Old Mill Pavilion", "San Antonio", "100 Mill Creek, San Antonio, TX",
					"Pavilion", "780.00", PricingUnit.DAY, 100, false, false, "0.00",
					"photo-1507504031003-b417219a0fde", VenueStatus.REJECTED,
					List.of("Parking", "Outdoor space"),
					"A covered riverside pavilion with plenty of room for community events and family get-togethers."));

	private final UserAccountService userAccountService;
	private final OwnerProfileService ownerProfileService;
	private final VenueRepository venueRepository;
	private final VenueAmenityRepository amenityRepository;
	private final VenueImageRepository imageRepository;
	private final VenueModerationEventRepository moderationEventRepository;

	public DevVenueSeeder(
			UserAccountService userAccountService,
			OwnerProfileService ownerProfileService,
			VenueRepository venueRepository,
			VenueAmenityRepository amenityRepository,
			VenueImageRepository imageRepository,
			VenueModerationEventRepository moderationEventRepository) {
		this.userAccountService = userAccountService;
		this.ownerProfileService = ownerProfileService;
		this.venueRepository = venueRepository;
		this.amenityRepository = amenityRepository;
		this.imageRepository = imageRepository;
		this.moderationEventRepository = moderationEventRepository;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments arguments) {
		User admin = userAccountService.ensureDevelopmentAccount(
				"dev-admin@venuelookup.invalid", "VenueLookup Development Admin", null, UserRole.ADMIN);
		List<User> owners = List.of(
				owner("dev-owner-1@venuelookup.invalid", "Demo Owner One"),
				owner("dev-owner-2@venuelookup.invalid", "Demo Owner Two"),
				owner("dev-owner-3@venuelookup.invalid", "Demo Owner Three"));

		for (SeedVenue seed : VENUES) {
			String address = seed.address();
			if (venueRepository.existsByNameAndStreetAddress(seed.name(), address)) {
				continue;
			}
			VenueOwnerProfile ownerProfile = ownerProfileService.requireForUser(ownerFor(seed.ownerId(), owners).getId());
			Venue venue = new Venue(
					ownerProfile,
					seed.name(),
					seed.type(),
					address,
					seed.city(),
					"TX",
					seed.description(),
					seed.pricing(),
					new BigDecimal(seed.price()),
					new BigDecimal(seed.discount()),
					seed.capacity(),
					seed.indoor(),
					supportedEvents(seed));
			if (seed.verified()) {
				venue.markVerified();
			}
			if (seed.status() == VenueStatus.APPROVED) {
				venue.approve(admin);
			}
			else if (seed.status() == VenueStatus.REJECTED) {
				venue.reject(admin, SEEDED_REJECTION_REASON);
			}
			Venue savedVenue = venueRepository.save(venue);
			amenityRepository.saveAll(seed.amenities().stream()
					.map(name -> new VenueAmenity(savedVenue, name))
					.toList());
			imageRepository.save(new VenueImage(
					savedVenue, imageUrl(seed.imageAsset()), "Photo of " + seed.name(), 0));
			if (seed.status() != VenueStatus.PENDING) {
				moderationEventRepository.save(new VenueModerationEvent(
						savedVenue, admin, VenueStatus.PENDING, seed.status(), savedVenue.getRejectionReason()));
			}
		}
	}

	private User owner(String email, String displayName) {
		return userAccountService.ensureDevelopmentAccount(
				email, displayName, displayName + "'s Venue Co.", UserRole.OWNER);
	}

	private User ownerFor(String ownerId, List<User> owners) {
		int index = Integer.parseInt(ownerId.substring("owner-".length())) - 1;
		return owners.get(index);
	}

	private Set<VenueEventType> supportedEvents(SeedVenue venue) {
		Set<String> amenities = Set.copyOf(venue.amenities());
		EnumSet<VenueEventType> result = EnumSet.noneOf(VenueEventType.class);
		addEvents(result, List.of("Birthday", "Baby Shower", "Engagement", "Private Party"));
		if (venue.capacity() >= 40 && amenities.contains("Parking")) {
			addEvents(result, List.of("Wedding"));
		}
		if (amenities.contains("Wi-Fi")) {
			addEvents(result, List.of("Corporate Event", "Workshop"));
		}
		if (venue.type().toLowerCase(Locale.ROOT).matches(".*(studio|loft|garden|estate|creative).*")
				|| amenities.contains("Outdoor space")) {
			addEvents(result, List.of("Photoshoot"));
		}
		return result;
	}

	private void addEvents(Set<VenueEventType> result, List<String> labels) {
		labels.stream().map(VenueEventType::fromLabel).forEach(result::add);
	}

	private String imageUrl(String assetId) {
		return "https://images.unsplash.com/" + assetId + "?auto=format&fit=crop&w=1200&q=85";
	}

	private record SeedVenue(
			String ownerId,
			String name,
			String city,
			String address,
			String type,
			String price,
			PricingUnit pricing,
			int capacity,
			boolean indoor,
			boolean verified,
			String discount,
			String imageAsset,
			VenueStatus status,
			List<String> amenities,
			String description) {
	}
}
