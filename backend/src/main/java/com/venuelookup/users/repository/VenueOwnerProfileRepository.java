package com.venuelookup.users.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.venuelookup.users.entity.VenueOwnerProfile;

public interface VenueOwnerProfileRepository extends JpaRepository<VenueOwnerProfile, UUID> {

	boolean existsByUser_Id(UUID userId);

	Optional<VenueOwnerProfile> findByUser_Id(UUID userId);
}
