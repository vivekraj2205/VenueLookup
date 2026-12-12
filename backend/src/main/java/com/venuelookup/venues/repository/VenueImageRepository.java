package com.venuelookup.venues.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.venuelookup.venues.entity.VenueImage;

public interface VenueImageRepository extends JpaRepository<VenueImage, UUID> {

	List<VenueImage> findAllByVenue_IdInOrderByVenue_IdAscDisplayOrderAsc(Collection<UUID> venueIds);
}
