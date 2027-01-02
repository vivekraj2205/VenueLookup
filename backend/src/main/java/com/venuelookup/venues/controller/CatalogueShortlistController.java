package com.venuelookup.venues.controller;

import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.venuelookup.venues.dto.CatalogueMatch;
import com.venuelookup.venues.dto.CatalogueCandidatePool;
import com.venuelookup.venues.service.CatalogueShortlistService;
import com.venuelookup.venues.service.CatalogueShortlistService.Layout;

@RestController
public class CatalogueShortlistController {

	private final CatalogueShortlistService service;

	public CatalogueShortlistController(CatalogueShortlistService service) {
		this.service = service;
	}

	@GetMapping("/api/v1/venues/shortlist")
	public List<CatalogueMatch> shortlist(
			@RequestParam(required = false) @Size(max = 100) String city,
            @RequestParam(required = false) @Size(max = 2) String state,
			@RequestParam @Min(1) @Max(10000) int guestCount,
			@RequestParam(defaultValue = "UNSPECIFIED") Layout layout,
			@RequestParam(defaultValue = "false") boolean outsideCateringRequired,
			@RequestParam(required = false) @Size(max = 40) String event,
			@RequestParam(required = false) @Size(max = 10) String space,
			@RequestParam(required = false) @Size(max = 11) List<@NotBlank @Size(max = 40) String> amenities,
            @RequestParam(required = false) @Min(1) @Max(1000000000) Long budgetUsdCents,
            @RequestParam(required = false) String budgetInr) {
		rejectLegacyBudget(budgetInr);
        return service.search(city, state, guestCount, layout, outsideCateringRequired, event, space, amenities, budgetUsdCents);
	}
    @GetMapping("/api/v1/venues/shortlist/candidates")
    public CatalogueCandidatePool candidates(
            @RequestParam(required = false) @Size(max = 100) String city,
            @RequestParam(required = false) @Size(max = 2) String state,
            @RequestParam @Min(1) @Max(10000) int guestCount,
            @RequestParam(defaultValue = "UNSPECIFIED") Layout layout,
            @RequestParam(defaultValue = "false") boolean outsideCateringRequired,
            @RequestParam(required = false) @Size(max = 40) String event,
            @RequestParam(required = false) @Size(max = 10) String space,
            @RequestParam(required = false) @Size(max = 11) List<@NotBlank @Size(max = 40) String> amenities,
            @RequestParam(required = false) @Min(1) @Max(1000000000) Long budgetUsdCents,
            @RequestParam(required = false) String budgetInr) {
        rejectLegacyBudget(budgetInr);
        return service.candidates(city, state, guestCount, layout, outsideCateringRequired, event, space, amenities, budgetUsdCents);
    }
    private static void rejectLegacyBudget(String value) {
        if(value!=null) throw new com.venuelookup.venues.service.InvalidVenueSearchException("budgetInr","unsupported_value","Use USD cents for US listings; INR is not accepted.");
    }
}
