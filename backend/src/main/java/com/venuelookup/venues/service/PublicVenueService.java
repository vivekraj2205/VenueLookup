package com.venuelookup.venues.service;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.transaction.Transactional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import com.venuelookup.venues.dto.PageEnvelope;
import com.venuelookup.venues.dto.VenueImageResponse;
import com.venuelookup.venues.dto.VenueResponse;
import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.entity.VenueAmenity;
import com.venuelookup.venues.entity.VenueEventType;
import com.venuelookup.venues.entity.VenueImage;
import com.venuelookup.venues.entity.VenueStatus;
import com.venuelookup.venues.pricing.PricingCalculator;
import com.venuelookup.venues.repository.VenueAmenityRepository;
import com.venuelookup.venues.repository.VenueImageRepository;
import com.venuelookup.venues.repository.VenueRepository;
import com.venuelookup.venues.repository.VenueSpecifications;

@Service
public class PublicVenueService {

	private final VenueRepository venueRepository;
	private final VenueAmenityRepository amenityRepository;
	private final VenueImageRepository imageRepository;

	public PublicVenueService(
			VenueRepository venueRepository,
			VenueAmenityRepository amenityRepository,
			VenueImageRepository imageRepository) {
		this.venueRepository = venueRepository;
		this.amenityRepository = amenityRepository;
		this.imageRepository = imageRepository;
	}

	@Transactional
	public PageEnvelope<VenueResponse> search(VenueSearchCriteria criteria) {
		Page<Venue> venues = venueRepository.findAll(
				VenueSpecifications.matching(criteria),
				PageRequest.of(criteria.page(), criteria.size(), sortFor(criteria.sort())));
		List<VenueResponse> content = mapAll(venues.getContent());
		return new PageEnvelope<>(
				content,
				venues.getNumber(),
				venues.getSize(),
				venues.getTotalElements(),
				venues.getTotalPages(),
				venues.hasNext());
	}

	@Transactional
	public VenueResponse getApprovedVenue(UUID id) {
		Venue venue = venueRepository.findByIdAndStatus(id, VenueStatus.APPROVED)
				.orElseThrow(VenueNotFoundException::new);
		return mapAll(List.of(venue)).getFirst();
	}

	private List<VenueResponse> mapAll(List<Venue> venues) {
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
				PricingCalculator.estimate(venue.getPrice(), venue.getPricingUnit(), venue.getDiscountPercent()));
	}

	private Sort sortFor(VenueSort sort) {
		return switch (sort) {
			case PRICE_ASC -> Sort.by(Sort.Order.asc("estimatedBookingCost"), Sort.Order.asc("id"));
			case PRICE_DESC -> Sort.by(Sort.Order.desc("estimatedBookingCost"), Sort.Order.asc("id"));
			case RATING -> Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
			case RECOMMENDED -> Sort.by(
					Sort.Order.desc("verified"), Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
		};
	}
}
