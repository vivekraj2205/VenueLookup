package com.venuelookup.venues.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.venuelookup.venues.entity.VenueAmenity;

public interface VenueAmenityRepository extends JpaRepository<VenueAmenity, UUID> {
}
