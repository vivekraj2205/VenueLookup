package com.venuelookup.venues.repository;

import java.util.UUID;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.venuelookup.venues.entity.VenueModerationEvent;

public interface VenueModerationEventRepository extends JpaRepository<VenueModerationEvent, UUID> {

	List<VenueModerationEvent> findAllByVenue_IdOrderByCreatedAtAsc(UUID venueId);
}
