package com.venuelookup.venues.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.venuelookup.venues.entity.VenueImage;

public interface VenueImageRepository extends JpaRepository<VenueImage, UUID> {
}
