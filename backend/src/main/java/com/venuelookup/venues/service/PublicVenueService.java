package com.venuelookup.venues.service;

import java.util.List;
import java.util.UUID;

import jakarta.transaction.Transactional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import com.venuelookup.venues.dto.PageEnvelope;
import com.venuelookup.venues.dto.VenueResponse;
import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.entity.VenueStatus;
import com.venuelookup.venues.repository.VenueRepository;
import com.venuelookup.venues.repository.VenueSpecifications;

@Service
public class PublicVenueService {

	private final VenueRepository venueRepository;
	private final VenueResponseMapper responseMapper;

	public PublicVenueService(
			VenueRepository venueRepository,
			VenueResponseMapper responseMapper) {
		this.venueRepository = venueRepository;
		this.responseMapper = responseMapper;
	}

	@Transactional
	public PageEnvelope<VenueResponse> search(VenueSearchCriteria criteria) {
		Page<Venue> venues = venueRepository.findAll(
				VenueSpecifications.matching(criteria),
				PageRequest.of(criteria.page(), criteria.size(), sortFor(criteria.sort())));
		List<VenueResponse> content = responseMapper.mapAll(venues.getContent());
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
		return responseMapper.mapAll(List.of(venue)).getFirst();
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
