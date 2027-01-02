package com.venuelookup.venues.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.security.MessageDigest;
import java.util.HexFormat;
import tools.jackson.databind.ObjectMapper;
import com.venuelookup.venues.dto.ModerationReview;
import com.venuelookup.users.entity.UserRole;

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
    private final ObjectMapper json;

	public VenueModerationService(
			VenueRepository venueRepository,
			VenueModerationEventRepository moderationEventRepository,
			UserAccountService userAccountService,
			VenueResponseMapper responseMapper, ObjectMapper json) {
		this.venueRepository = venueRepository;
		this.moderationEventRepository = moderationEventRepository;
		this.userAccountService = userAccountService;
		this.responseMapper = responseMapper;
        this.json = json;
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
		Venue venue = venueRepository.findLockedById(venueId).orElseThrow(VenueNotFoundException::new);
        return transition(userAccountService.requireById(actorId),venue,reason,approve);
    }

    @Transactional
    public ModerationReview.Snapshot inspect(UUID actorId, UUID venueId) {
        requireAdmin(actorId);
        return snapshot(venueRepository.findLockedById(venueId).orElseThrow(VenueNotFoundException::new));
    }

    @Transactional
    public AdminVenueResponse review(UUID actorId, UUID venueId, ModerationReview.Decision decision) {
        User actor=requireAdmin(actorId);
        Venue venue=venueRepository.findLockedById(venueId).orElseThrow(VenueNotFoundException::new);
        var snapshot=snapshot(venue);
        if(!snapshot.revision().equals(decision.expectedRevision()) || !Boolean.TRUE.equals(decision.independentlyReviewed()))
            throw new VenueModerationConflictException();
        if(decision.outcome()==ModerationReview.Outcome.APPROVE) {
            if(!"US".equals(venue.getCountryCode()) || decision.reason()!=null) throw new VenueModerationConflictException();
            return transition(actor,venue,null,true);
        }
        if(decision.reason()==null || decision.reason().isBlank() || decision.reason().length()>1000)
            throw new VenueInputException("reason","invalid_value","A rejection reason is required");
        return transition(actor,venue,decision.reason().trim(),false);
    }

    private User requireAdmin(UUID actorId) {
        User actor=userAccountService.requireById(actorId);
        if(actor.getRole()!=UserRole.ADMIN) throw new VenueModerationConflictException();
        return actor;
    }

    private ModerationReview.Snapshot snapshot(Venue venue) {
        if(venue.getStatus()!=VenueStatus.PENDING) throw new VenueModerationConflictException();
        VenueResponse response=responseMapper.mapAll(List.of(venue)).getFirst();
        var owner=venue.getOwnerProfile();
        // Stable serialized, complete reviewed listing, including image and amenity
        // contents, plus owner association and timestamp. A venue row lock is held
        // here and through decision; owner writes acquire the same lock.
        try {
            byte[] bytes=json.writeValueAsBytes(List.of(response,owner.getId(),owner.getBusinessName(),venue.getUpdatedAt()));
            String revision=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            return new ModerationReview.Snapshot(response,venue.getStatus(),owner.getId(),owner.getBusinessName(),revision);
        } catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    private AdminVenueResponse transition(User actor, Venue venue, String reason, boolean approve) {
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
