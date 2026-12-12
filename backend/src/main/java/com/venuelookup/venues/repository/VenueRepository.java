package com.venuelookup.venues.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.entity.VenueStatus;

public interface VenueRepository extends JpaRepository<Venue, UUID>, JpaSpecificationExecutor<Venue> {

	java.util.Optional<Venue> findByIdAndStatus(UUID id, VenueStatus status);
}
