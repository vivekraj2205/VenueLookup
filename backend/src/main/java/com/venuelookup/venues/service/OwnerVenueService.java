package com.venuelookup.venues.service;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.transaction.Transactional;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.venuelookup.users.entity.VenueOwnerProfile;
import com.venuelookup.users.service.OwnerProfileService;
import com.venuelookup.venues.dto.ImageOrderRequest;
import com.venuelookup.venues.dto.OwnerImageResponse;
import com.venuelookup.venues.dto.OwnerVenueResponse;
import com.venuelookup.venues.dto.VenueResponse;
import com.venuelookup.venues.dto.VenueWriteRequest;
import com.venuelookup.venues.entity.Amenity;
import com.venuelookup.venues.entity.PricingUnit;
import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.entity.VenueAmenity;
import com.venuelookup.venues.entity.VenueEventType;
import com.venuelookup.venues.entity.VenueImage;
import com.venuelookup.venues.entity.VenueModerationEvent;
import com.venuelookup.venues.entity.VenueStatus;
import com.venuelookup.venues.repository.VenueAmenityRepository;
import com.venuelookup.venues.repository.VenueImageRepository;
import com.venuelookup.venues.repository.VenueModerationEventRepository;
import com.venuelookup.venues.repository.VenueRepository;
import com.venuelookup.venues.storage.ImageProcessingException;
import com.venuelookup.venues.storage.ImageProcessor;
import com.venuelookup.venues.storage.ImageStoragePort;
import com.venuelookup.venues.storage.ProcessedImage;

@Service
public class OwnerVenueService {

	private static final int MAX_IMAGES_PER_VENUE = 10;

	private final OwnerProfileService ownerProfileService;
	private final VenueRepository venueRepository;
	private final VenueAmenityRepository amenityRepository;
	private final VenueImageRepository imageRepository;
	private final VenueModerationEventRepository moderationEventRepository;
	private final VenueResponseMapper responseMapper;
	private final ImageProcessor imageProcessor;
	private final ImageStoragePort imageStorage;

	public OwnerVenueService(
			OwnerProfileService ownerProfileService,
			VenueRepository venueRepository,
			VenueAmenityRepository amenityRepository,
			VenueImageRepository imageRepository,
			VenueModerationEventRepository moderationEventRepository,
			VenueResponseMapper responseMapper,
			ImageProcessor imageProcessor,
			ImageStoragePort imageStorage) {
		this.ownerProfileService = ownerProfileService;
		this.venueRepository = venueRepository;
		this.amenityRepository = amenityRepository;
		this.imageRepository = imageRepository;
		this.moderationEventRepository = moderationEventRepository;
		this.responseMapper = responseMapper;
		this.imageProcessor = imageProcessor;
		this.imageStorage = imageStorage;
	}

	@Transactional
	public OwnerVenueResponse create(UUID userId, VenueWriteRequest request) {
		VenueOwnerProfile ownerProfile = ownerProfileService.requireForUser(userId);
		Venue venue = new Venue(
				ownerProfile,
				trim(request.name()),
				trim(request.type()),
				trim(request.address()),
				trim(request.city()),
				trim(request.state()).toUpperCase(java.util.Locale.ROOT),
				trim(request.description()),
				request.pricing(),
				request.price(),
				request.discount(),
				request.capacity(),
				request.indoor(),
				parseEvents(request.eventTypes()));
		setMarket(venue,request);
        venueRepository.save(venue);
		saveAmenities(venue, parseAmenities(request.amenities()));
		return response(venue);
	}

	@Transactional
	public OwnerVenueResponse update(UUID userId, UUID venueId, VenueWriteRequest request) {
		Venue venue = requireOwnedVenue(userId, venueId);
		VenueOwnerProfile ownerProfile = ownerProfileService.requireForUser(userId);
		VenueStatus previousStatus = venue.getStatus();
		venue.updateListing(
				trim(request.name()),
				trim(request.type()),
				trim(request.address()),
				trim(request.city()),
				trim(request.state()).toUpperCase(java.util.Locale.ROOT),
				trim(request.description()),
				request.pricing(),
				request.price(),
				request.discount(),
				request.capacity(),
				request.indoor(),
				parseEvents(request.eventTypes()));
		setMarket(venue,request);
        // A submitted owner edit (including amenities, capacity or price)
        // must never silently change an approved public listing.
        venue.markMaterialEdit();
        amenityRepository.deleteAllByVenue_Id(venueId);
        // Hibernate may schedule INSERT before DELETE in one flush. Remove the
        // old rows before inserting replacements with the same unique labels.
        amenityRepository.flush();
		saveAmenities(venue, parseAmenities(request.amenities()));
		recordTransition(venue, ownerProfile, previousStatus);
		return response(venue);
	}

    private static void setMarket(Venue venue, VenueWriteRequest request) {
        String country=request.country()==null ? venue.getCountryCode() : request.country();
        if (country!=null && (!"US".equals(country)||!UsMarket.isState(venue.getStateCode())))
            throw new VenueInputException("state","invalid_value","US listings require a valid US state or DC.");
        venue.setCountryCode(country);
    }

	@Transactional
	public List<OwnerVenueResponse> listMine(UUID userId) {
		List<Venue> venues = venueRepository.findAllByOwnerProfile_User_IdOrderByCreatedAtDesc(userId);
		List<VenueResponse> responses = responseMapper.mapAll(venues);
		List<OwnerVenueResponse> result = new ArrayList<>(venues.size());
		for (int index = 0; index < venues.size(); index++) {
			Venue venue = venues.get(index);
			result.add(new OwnerVenueResponse(responses.get(index), venue.getStatus(), venue.getRejectionReason()));
		}
		return List.copyOf(result);
	}

	@Transactional
	public OwnerVenueResponse resubmit(UUID userId, UUID venueId) {
		Venue venue = requireOwnedVenue(userId, venueId);
		VenueOwnerProfile ownerProfile = ownerProfileService.requireForUser(userId);
		VenueStatus previousStatus = venue.getStatus();
		venue.resubmit();
		recordTransition(venue, ownerProfile, previousStatus);
		return response(venue);
	}

	@Transactional
	public OwnerImageResponse uploadImage(UUID userId, UUID venueId, MultipartFile file, String altText) {
		Venue venue = requireOwnedVenue(userId, venueId);
		VenueOwnerProfile ownerProfile = ownerProfileService.requireForUser(userId);
		if (altText == null || altText.isBlank() || altText.length() > 255) {
			throw new VenueInputException("altText", "invalid_value", "Alt text is required and must be at most 255 characters");
		}
		if (imageRepository.countByVenue_Id(venueId) >= MAX_IMAGES_PER_VENUE) {
			throw new VenueInputException("file", "image_limit", "A venue can have at most 10 images");
		}
		byte[] rawImage;
		try {
			rawImage = file.getBytes();
		}
		catch (java.io.IOException exception) {
			throw new ImageProcessingException("Image upload could not be read", exception);
		}
		ProcessedImage processed = imageProcessor.process(rawImage);
		ImageStoragePort.StoredImage stored = imageStorage.store(
				processed.bytes(), processed.contentType(), processed.extension());
		VenueStatus previousStatus = venue.getStatus();
		try {
			int order = (int) imageRepository.countByVenue_Id(venueId);
			VenueImage image = imageRepository.save(new VenueImage(
					venue, stored.url(), altText.trim(), order, stored.storageKey()));
			venue.markMaterialEdit();
			recordTransition(venue, ownerProfile, previousStatus);
			return new OwnerImageResponse(
					image.getId(), image.getImageUrl(), image.getAltText(), image.getDisplayOrder());
		}
		catch (RuntimeException exception) {
			try {
				imageStorage.delete(stored.storageKey());
			}
			catch (RuntimeException cleanupFailure) {
				exception.addSuppressed(cleanupFailure);
			}
			throw exception;
		}
	}

	@Transactional
	public List<OwnerImageResponse> reorderImages(UUID userId, UUID venueId, ImageOrderRequest request) {
		Venue venue = requireOwnedVenue(userId, venueId);
		VenueOwnerProfile ownerProfile = ownerProfileService.requireForUser(userId);
		List<VenueImage> images = imageRepository.findAllByVenue_IdOrderByDisplayOrderAsc(venueId);
		Set<UUID> requestedIds = new LinkedHashSet<>(request.imageIds());
		if (requestedIds.size() != request.imageIds().size()
				|| !requestedIds.equals(images.stream().map(VenueImage::getId).collect(java.util.stream.Collectors.toSet()))) {
			throw new VenueInputException("imageIds", "invalid_value", "Image IDs must list every venue image exactly once");
		}
		if (images.stream().map(VenueImage::getId).toList().equals(request.imageIds())) {
			return images.stream()
					.map(image -> new OwnerImageResponse(
							image.getId(), image.getImageUrl(), image.getAltText(), image.getDisplayOrder()))
					.toList();
		}
		int offset = images.stream().mapToInt(VenueImage::getDisplayOrder).max().orElse(0) + images.size() + 1;
		imageRepository.shiftDisplayOrders(venueId, offset);
		for (int index = 0; index < request.imageIds().size(); index++) {
			UUID imageId = request.imageIds().get(index);
			VenueImage image = images.stream().filter(candidate -> candidate.getId().equals(imageId)).findFirst().orElseThrow();
			image.setDisplayOrder(index);
		}
		imageRepository.saveAll(images);
		VenueStatus previousStatus = venue.getStatus();
		venue.markMaterialEdit();
		recordTransition(venue, ownerProfile, previousStatus);
		return images.stream()
				.sorted(java.util.Comparator.comparingInt(VenueImage::getDisplayOrder))
				.map(image -> new OwnerImageResponse(
						image.getId(), image.getImageUrl(), image.getAltText(), image.getDisplayOrder()))
				.toList();
	}

	@Transactional
	public void deleteImage(UUID userId, UUID venueId, UUID imageId) {
		Venue venue = requireOwnedVenue(userId, venueId);
		VenueOwnerProfile ownerProfile = ownerProfileService.requireForUser(userId);
		VenueImage image = imageRepository.findByIdAndVenue_Id(imageId, venueId)
				.orElseThrow(VenueNotFoundException::new);
		VenueStatus previousStatus = venue.getStatus();
		imageRepository.delete(image);
		if (image.getStorageKey() != null) {
			imageStorage.delete(image.getStorageKey());
		}
		venue.markMaterialEdit();
		recordTransition(venue, ownerProfile, previousStatus);
	}

	private Venue requireOwnedVenue(UUID userId, UUID venueId) {
		return venueRepository.findLockedByIdAndOwnerProfile_User_Id(venueId, userId)
				.orElseThrow(VenueNotFoundException::new);
	}

	private void saveAmenities(Venue venue, Set<Amenity> amenities) {
		List<VenueAmenity> entities = amenities.stream()
				.map(amenity -> new VenueAmenity(venue, amenity.label()))
				.toList();
		amenityRepository.saveAll(entities);
	}

	private OwnerVenueResponse response(Venue venue) {
		VenueResponse response = responseMapper.mapAll(List.of(venue)).getFirst();
		return new OwnerVenueResponse(response, venue.getStatus(), venue.getRejectionReason());
	}

	private Set<VenueEventType> parseEvents(List<String> labels) {
		EnumSet<VenueEventType> result = EnumSet.noneOf(VenueEventType.class);
		for (String label : labels) {
			try {
				if (!result.add(VenueEventType.fromLabel(label))) {
					throw new VenueInputException("eventTypes", "duplicate", "Event types must not be repeated");
				}
			}
			catch (IllegalArgumentException exception) {
				throw new VenueInputException("eventTypes", "unsupported_value", "Unsupported event type");
			}
		}
		return result;
	}

	private Set<Amenity> parseAmenities(List<String> labels) {
		EnumSet<Amenity> result = EnumSet.noneOf(Amenity.class);
		if (labels == null) {
			return result;
		}
		for (String label : labels) {
			try {
				if (!result.add(Amenity.fromLabel(label))) {
					throw new VenueInputException("amenities", "duplicate", "Amenities must not be repeated");
				}
			}
			catch (IllegalArgumentException exception) {
				throw new VenueInputException("amenities", "unsupported_value", "Unsupported venue amenity");
			}
		}
		return result;
	}

	private void recordTransition(Venue venue, VenueOwnerProfile ownerProfile, VenueStatus previousStatus) {
		if (previousStatus != venue.getStatus()) {
			moderationEventRepository.save(new VenueModerationEvent(
					venue, ownerProfile.getUser(), previousStatus, venue.getStatus(), venue.getRejectionReason()));
		}
	}

	private String trim(String value) {
		return value.trim();
	}
}
