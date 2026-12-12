package com.venuelookup.venues.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.transaction.Transactional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import com.venuelookup.users.entity.User;
import com.venuelookup.users.service.UserAccountService;
import com.venuelookup.venues.dto.AdminVenueResponse;
import com.venuelookup.venues.dto.PageEnvelope;
import com.venuelookup.venues.dto.VenueResponse;
import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.entity.VenueModerationEvent;
import com.venuelookup.venues.entity.VenueStatus;
import com.venuelookup.venues.repository.VenueModerationEventRepository;
import com.venuelookup.venues.repository.VenueRepository;

@Service
public class VenueModerationService {

	private static final int MAX_PAGE_SIZE = 50;

	private final VenueRepository venueRepository;
	private final VenueModerationEventRepository moderationEventRepository;
	private final UserAccountService userAccountService;
	private final VenueResponseMapper responseMapper;

	public VenueModerationService(
			VenueRepository venueRepository,
			VenueModerationEventRepository moderationEventRepository,
			UserAccountService userAccountService,
			VenueResponseMapper responseMapper) {
		this.venueRepository = venueRepository;
		this.moderationEventRepository = moderationEventRepository;
		this.userAccountService = userAccountService;
		this.responseMapper = responseMapper;
	}

	@Transactional
	public PageEnvelope<AdminVenueResponse> list(VenueStatus status, int page, int size) {
		if (status == null) {
			throw new VenueInputException("status", "invalid_value", "A venue status is required");
		}
		if (page < 0) {
			throw new VenueInputException("page", "invalid_value", "Page must be zero or greater");
		}
		if (size < 1 || size > MAX_PAGE_SIZE) {
			throw new VenueInputException("size", "invalid_value", "Page size must be between 1 and 50");
		}
		Page<Venue> venues = venueRepository.findAllByStatus(
				status,
				PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"))));
		List<VenueResponse> venueResponses = responseMapper.mapAll(venues.getContent());
		List<AdminVenueResponse> content = new ArrayList<>(venues.getContent().size());
		for (int index = 0; index < venues.getContent().size(); index++) {
			Venue venue = venues.getContent().get(index);
			content.add(new AdminVenueResponse(
					venueResponses.get(index), venue.getStatus(), venue.getRejectionReason()));
		}
		return new PageEnvelope<>(
				List.copyOf(content),
				venues.getNumber(),
				venues.getSize(),
				venues.getTotalElements(),
				venues.getTotalPages(),
				venues.hasNext());
	}

	@Transactional
	public AdminVenueResponse approve(UUID actorId, UUID venueId) {
		return transition(actorId, venueId, null, true);
	}

	@Transactional
	public AdminVenueResponse reject(UUID actorId, UUID venueId, String reason) {
		if (reason == null || reason.isBlank() || reason.length() > 1000) {
			throw new VenueInputException("reason", "invalid_value", "A rejection reason of at most 1000 characters is required");
		}
		return transition(actorId, venueId, reason, false);
	}

	private AdminVenueResponse transition(UUID actorId, UUID venueId, String reason, boolean approve) {
		Venue venue = venueRepository.findById(venueId).orElseThrow(VenueNotFoundException::new);
		User actor = userAccountService.requireById(actorId);
		VenueStatus previousStatus = venue.getStatus();
		try {
			if (approve) {
				venue.approve(actor);
			}
			else {
				venue.reject(actor, reason);
			}
		}
		catch (IllegalStateException exception) {
			throw new VenueModerationConflictException();
		}
		moderationEventRepository.save(new VenueModerationEvent(
				venue, actor, previousStatus, venue.getStatus(), venue.getRejectionReason()));
		return response(venue);
	}

	private AdminVenueResponse response(Venue venue) {
		return new AdminVenueResponse(
				responseMapper.mapAll(List.of(venue)).getFirst(),
				venue.getStatus(),
				venue.getRejectionReason());
	}
}
