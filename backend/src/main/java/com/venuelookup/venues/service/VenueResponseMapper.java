package com.venuelookup.venues.service;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.venuelookup.venues.dto.VenueImageResponse;
import com.venuelookup.venues.dto.VenueResponse;
import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.entity.VenueAmenity;
import com.venuelookup.venues.entity.VenueEventType;
import com.venuelookup.venues.entity.VenueImage;
import com.venuelookup.venues.pricing.PricingCalculator;
import com.venuelookup.venues.repository.VenueAmenityRepository;
import com.venuelookup.venues.repository.VenueImageRepository;

@Component
public class VenueResponseMapper {

	private final VenueAmenityRepository amenityRepository;
	private final VenueImageRepository imageRepository;

	public VenueResponseMapper(
			VenueAmenityRepository amenityRepository,
			VenueImageRepository imageRepository) {
		this.amenityRepository = amenityRepository;
		this.imageRepository = imageRepository;
	}

	public List<VenueResponse> mapAll(List<Venue> venues) {
		if (venues.isEmpty()) {
			return List.of();
		}
		List<UUID> venueIds = venues.stream().map(Venue::getId).toList();
		Map<UUID, List<VenueAmenity>> amenitiesByVenue = amenityRepository
				.findAllByVenue_IdIn(venueIds)
				.stream()
				.collect(Collectors.groupingBy(amenity -> amenity.getVenue().getId()));
		Map<UUID, List<VenueImage>> imagesByVenue = imageRepository
				.findAllByVenue_IdInOrderByVenue_IdAscDisplayOrderAsc(venueIds)
				.stream()
				.collect(Collectors.groupingBy(image -> image.getVenue().getId(), LinkedHashMap::new, Collectors.toList()));

		return venues.stream()
				.map(venue -> toResponse(
						venue,
						amenitiesByVenue.getOrDefault(venue.getId(), List.of()),
						imagesByVenue.getOrDefault(venue.getId(), List.of())))
				.toList();
	}

	private VenueResponse toResponse(
			Venue venue,
			Collection<VenueAmenity> venueAmenities,
			List<VenueImage> venueImages) {
		List<VenueImageResponse> images = venueImages.stream()
				.sorted(Comparator.comparingInt(VenueImage::getDisplayOrder))
				.map(image -> new VenueImageResponse(image.getImageUrl(), image.getAltText(), image.getDisplayOrder()))
				.toList();
		List<String> amenities = venueAmenities.stream()
				.map(VenueAmenity::getAmenityName)
				.sorted()
				.toList();
		LinkedHashSet<String> eventTypes = venue.getEventTypes().stream()
				.sorted()
				.map(VenueEventType::label)
				.collect(Collectors.toCollection(LinkedHashSet::new));
		return new VenueResponse(
				venue.getId(),
				venue.getName(),
				venue.getCity(),
				venue.getStateCode(),
				venue.getStreetAddress(),
				venue.getVenueType(),
				venue.getPrice(),
				venue.getPricingUnit(),
				venue.getCapacity(),
				null,
				0,
				images.isEmpty() ? null : images.getFirst().url(),
				images,
				amenities,
				venue.getDescription(),
				venue.isVerified(),
				venue.getDiscountPercent(),
				venue.isIndoor(),
				eventTypes,
				PricingCalculator.estimate(venue.getPrice(), venue.getPricingUnit(), venue.getDiscountPercent()),venue.getCountryCode());
	}
}
