package com.venuelookup.venues.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.venuelookup.venues.entity.VenueAmenity;

public interface VenueAmenityRepository extends JpaRepository<VenueAmenity, UUID> {

	List<VenueAmenity> findAllByVenue_IdIn(Collection<UUID> venueIds);

	void deleteAllByVenue_Id(UUID venueId);

	List<VenueAmenity> findAllByVenue_IdOrderByAmenityNameAsc(UUID venueId);
}
