package com.venuelookup.venues.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.venuelookup.venues.entity.VenueImage;
import com.venuelookup.venues.entity.VenueStatus;

public interface VenueImageRepository extends JpaRepository<VenueImage, UUID> {

	List<VenueImage> findAllByVenue_IdInOrderByVenue_IdAscDisplayOrderAsc(Collection<UUID> venueIds);

	List<VenueImage> findAllByVenue_IdOrderByDisplayOrderAsc(UUID venueId);

	long countByVenue_Id(UUID venueId);

	Optional<VenueImage> findByIdAndVenue_Id(UUID id, UUID venueId);

	boolean existsByStorageKey(String storageKey);
	boolean existsByStorageKeyAndVenue_Status(String storageKey, VenueStatus status);
	boolean existsByStorageKeyAndVenue_OwnerProfile_User_Id(String storageKey, UUID ownerUserId);

	@Modifying
	@Query("update VenueImage image set image.displayOrder = image.displayOrder + :offset where image.venue.id = :venueId")
	void shiftDisplayOrders(@Param("venueId") UUID venueId, @Param("offset") int offset);
}
