package com.venuelookup.venues.controller;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.venuelookup.venues.dto.PageEnvelope;
import com.venuelookup.venues.dto.VenueResponse;
import com.venuelookup.venues.service.PublicVenueService;
import com.venuelookup.venues.service.VenueSearchCriteria;

@RestController
@RequestMapping("/api/v1/venues")
@Tag(name = "Public venues", description = "Approved venue search and detail")
public class PublicVenueController {

	private final PublicVenueService venueService;

	public PublicVenueController(PublicVenueService venueService) {
		this.venueService = venueService;
	}

	@GetMapping
	@Operation(summary = "Search approved venues", description = "All supplied amenities are required. Results are paginated.")
	public PageEnvelope<VenueResponse> search(
			@Parameter(description = "City name or fragment", example = "Austin") @RequestParam(required = false) String city,
			@Parameter(description = "Supported event type", example = "Wedding") @RequestParam(required = false) String event,
			@Parameter(description = "Minimum venue capacity", example = "60") @RequestParam(required = false) Integer guests,
			@Parameter(description = "Maximum estimated booking total in USD", example = "900.00") @RequestParam(required = false) BigDecimal budget,
			@Parameter(description = "Required space type: indoor or outdoor", example = "indoor") @RequestParam(required = false) String space,
			@Parameter(description = "Every provided amenity must be present", example = "Parking") @RequestParam(required = false) List<String> amenities,
			@Parameter(description = "recommended, price-asc, price-desc, or rating", example = "recommended") @RequestParam(defaultValue = "recommended") String sort,
			@Parameter(description = "Zero-based page index", example = "0") @RequestParam(defaultValue = "0") int page,
			@Parameter(description = "Page size, 1-50", example = "20") @RequestParam(defaultValue = "20") int size, @RequestParam(required=false) String country) {
		VenueSearchCriteria criteria = VenueSearchCriteria.create(
				city, event, guests, budget, space, amenities, sort, page, size);
		return venueService.search(criteria,country);
	}

	@GetMapping("/{id}")
	@Operation(summary = "Get approved venue detail", description = "Includes images, amenities, event support, and a booking estimate.")
	public VenueResponse getById(@PathVariable UUID id,@RequestParam(required=false) String country) {
		return venueService.getApprovedVenue(id,country);
	}
}
