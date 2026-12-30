package com.venuelookup.venues.controller;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.venuelookup.venues.dto.AdminVenueResponse;
import com.venuelookup.venues.dto.ModerationReview;
import com.venuelookup.venues.dto.PageEnvelope;
import com.venuelookup.venues.dto.VenueRejectionRequest;
import com.venuelookup.venues.entity.VenueStatus;
import com.venuelookup.venues.service.VenueModerationService;

@RestController
@RequestMapping("/api/v1/admin/venues")
@PreAuthorize("hasRole('ADMIN')")
public class AdminVenueController {

	private final VenueModerationService moderationService;

	public AdminVenueController(VenueModerationService moderationService) {
		this.moderationService = moderationService;
	}

	@GetMapping
	public PageEnvelope<AdminVenueResponse> list(
			@RequestParam(defaultValue = "PENDING") VenueStatus status,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return moderationService.list(status, page, size);
	}

	@PostMapping("/{venueId}/approve")
	public AdminVenueResponse approve(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID venueId) {
		return moderationService.approve(userId(jwt), venueId);
	}

	@PostMapping("/{venueId}/reject")
	public AdminVenueResponse reject(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID venueId,
			@Valid @RequestBody VenueRejectionRequest request) {
		return moderationService.reject(userId(jwt), venueId, request.reason());
	}

    @GetMapping("/{venueId}/moderation")
    public ModerationReview.Snapshot inspect(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID venueId) {
        return moderationService.inspect(userId(jwt),venueId);
    }

    @PostMapping("/{venueId}/moderation")
    public AdminVenueResponse review(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID venueId,
            @Valid @RequestBody ModerationReview.Decision decision) {
        return moderationService.review(userId(jwt),venueId,decision);
    }

    private UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
