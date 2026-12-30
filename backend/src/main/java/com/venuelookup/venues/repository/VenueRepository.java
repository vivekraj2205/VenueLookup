package com.venuelookup.venues.repository;

import java.util.UUID;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.entity.VenueStatus;

public interface VenueRepository extends JpaRepository<Venue, UUID>, JpaSpecificationExecutor<Venue> {

	Optional<Venue> findByIdAndStatus(UUID id, VenueStatus status);

	Optional<Venue> findByIdAndOwnerProfile_User_Id(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Venue> findLockedByIdAndOwnerProfile_User_Id(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Venue> findLockedById(UUID id);

	Optional<Venue> findByNameAndStreetAddress(String name, String streetAddress);

	List<Venue> findAllByOwnerProfile_User_IdOrderByCreatedAtDesc(UUID userId);

	Page<Venue> findAllByStatus(VenueStatus status, Pageable pageable);

	boolean existsByNameAndStreetAddress(String name, String streetAddress);

	@EntityGraph(attributePaths = {"eventTypes", "ownerProfile", "ownerProfile.user"})
	@Query("select distinct venue from Venue venue where venue.id in :ids")
	List<Venue> findAllWithBookingInfoByIds(@Param("ids") Collection<UUID> ids);
}
