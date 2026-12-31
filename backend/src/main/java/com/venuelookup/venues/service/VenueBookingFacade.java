package com.venuelookup.venues.service;

import java.util.Optional;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.transaction.Transactional;

import org.springframework.stereotype.Service;

import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.repository.VenueRepository;

@Service
public class VenueBookingFacade {

	private final VenueRepository venueRepository;

	public VenueBookingFacade(VenueRepository venueRepository) {
		this.venueRepository = venueRepository;
	}

	@Transactional
	public Optional<VenueBookingInfo> findBookingInfo(UUID venueId) {
		return venueRepository.findById(venueId).map(this::toBookingInfo);
	}

	@Transactional
	public Optional<VenueBookingInfo> findBookingInfo(String name, String address) {
		return venueRepository.findByNameAndStreetAddress(name, address).map(this::toBookingInfo);
	}

	/** Must participate in the caller's transaction; all legacy booking
	 * decisions for a venue take this row lock before loading mutable state.
	 */
	@Transactional(Transactional.TxType.MANDATORY)
	public boolean lockForDecision(UUID venueId) {
		return venueRepository.findLockedById(venueId).isPresent();
	}

	@Transactional
	public boolean isOwnedBy(UUID venueId, UUID ownerUserId) {
		return venueRepository.findByIdAndOwnerProfile_User_Id(venueId, ownerUserId).isPresent();
	}

	@Transactional
	public Map<UUID, VenueBookingInfo> findBookingInfos(Collection<UUID> venueIds) {
		if (venueIds.isEmpty()) {
			return Map.of();
		}
		return venueRepository.findAllWithBookingInfoByIds(venueIds).stream()
				.map(this::toBookingInfo)
				.collect(Collectors.toUnmodifiableMap(VenueBookingInfo::venueId, Function.identity()));
	}

	private VenueBookingInfo toBookingInfo(Venue venue) {
		return new VenueBookingInfo(
				venue,
				venue.getId(),
				venue.getName(),
				venue.getStatus() == com.venuelookup.venues.entity.VenueStatus.APPROVED,
				venue.getCapacity(),
				venue.getEventTypes().stream().map(com.venuelookup.venues.entity.VenueEventType::label)
						.collect(java.util.stream.Collectors.toUnmodifiableSet()),
				venue.getPrice(),
				venue.getPricingUnit(),
				venue.getDiscountPercent(),
				venue.getOwnerProfile().getUser().getId(),
				venue.getOwnerProfile().getBusinessName());
	}
}
