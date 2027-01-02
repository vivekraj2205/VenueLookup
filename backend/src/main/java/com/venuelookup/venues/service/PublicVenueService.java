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
	public PageEnvelope<VenueResponse> search(VenueSearchCriteria criteria) { return search(criteria,null); }

    @Transactional
    public PageEnvelope<VenueResponse> search(VenueSearchCriteria criteria,String country) {
        validateCountry(country);
        if(country!=null && criteria.budget()!=null)throw new InvalidVenueSearchException("budget","unsupported_value","Use reviewed USD minimums on the shortlist instead of legacy booking estimates.");
		Page<Venue> venues = venueRepository.findAll(
				VenueSpecifications.matching(criteria).and((root,q,builder)->country==null?builder.conjunction():builder.equal(root.get("countryCode"),country)),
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
	public VenueResponse getApprovedVenue(UUID id) { return getApprovedVenue(id,null); }

    @Transactional
    public VenueResponse getApprovedVenue(UUID id,String country) {
        validateCountry(country);
		Venue venue = venueRepository.findByIdAndStatus(id, VenueStatus.APPROVED)
				.orElseThrow(VenueNotFoundException::new);
		if(country!=null&&!country.equals(venue.getCountryCode()))throw new VenueNotFoundException();
        return responseMapper.mapAll(List.of(venue)).getFirst();
	}

	private static void validateCountry(String country){if(country!=null&&!"US".equals(country))throw new InvalidVenueSearchException("country","unsupported_value","Only explicit US market is supported.");}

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
