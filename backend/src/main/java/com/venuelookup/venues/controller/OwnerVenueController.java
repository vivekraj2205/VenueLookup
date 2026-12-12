package com.venuelookup.venues.controller;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.venuelookup.venues.dto.ImageOrderRequest;
import com.venuelookup.venues.dto.OwnerImageResponse;
import com.venuelookup.venues.dto.OwnerVenueResponse;
import com.venuelookup.venues.dto.VenueWriteRequest;
import com.venuelookup.venues.service.OwnerVenueService;

@RestController
@RequestMapping("/api/v1/owner/venues")
@PreAuthorize("hasRole('OWNER')")
public class OwnerVenueController {

	private final OwnerVenueService ownerVenueService;

	public OwnerVenueController(OwnerVenueService ownerVenueService) {
		this.ownerVenueService = ownerVenueService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public OwnerVenueResponse create(
			@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody VenueWriteRequest request) {
		return ownerVenueService.create(userId(jwt), request);
	}

	@PutMapping("/{venueId}")
	public OwnerVenueResponse update(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID venueId,
			@Valid @RequestBody VenueWriteRequest request) {
		return ownerVenueService.update(userId(jwt), venueId, request);
	}

	@GetMapping
	public List<OwnerVenueResponse> listMine(@AuthenticationPrincipal Jwt jwt) {
		return ownerVenueService.listMine(userId(jwt));
	}

	@PostMapping("/{venueId}/resubmit")
	public OwnerVenueResponse resubmit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID venueId) {
		return ownerVenueService.resubmit(userId(jwt), venueId);
	}

	@PostMapping(value = "/{venueId}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public OwnerImageResponse uploadImage(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID venueId,
			@RequestPart("file") MultipartFile file,
			@RequestParam("altText") String altText) {
		return ownerVenueService.uploadImage(userId(jwt), venueId, file, altText);
	}

	@PutMapping("/{venueId}/images/order")
	public List<OwnerImageResponse> reorderImages(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID venueId,
			@Valid @RequestBody ImageOrderRequest request) {
		return ownerVenueService.reorderImages(userId(jwt), venueId, request);
	}

	@DeleteMapping("/{venueId}/images/{imageId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteImage(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID venueId,
			@PathVariable UUID imageId) {
		ownerVenueService.deleteImage(userId(jwt), venueId, imageId);
	}

	private UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
