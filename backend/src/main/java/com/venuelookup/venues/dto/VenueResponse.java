package com.venuelookup.venues.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import com.venuelookup.venues.entity.PricingUnit;
import com.venuelookup.venues.pricing.PricingEstimate;

@Schema(description = "Approved venue listing. Rating is null and reviewCount is zero until real reviews exist.")
public record VenueResponse(
		@Schema(example = "3fa85f64-5717-4562-b3fc-2c963f66afa6") UUID id,
		@Schema(example = "The Glasshouse on 5th") String name,
		@Schema(example = "Austin") String city,
		@Schema(example = "TX") String state,
		@Schema(example = "501 W 5th St, Austin, TX") String address,
		@Schema(example = "Modern loft") String type,
		@Schema(example = "180.00") BigDecimal price,
		@Schema(example = "HOUR") PricingUnit pricing,
		@Schema(example = "80") int capacity,
		BigDecimal rating,
		@Schema(example = "0") 		int reviewCount,
		String image,
		List<VenueImageResponse> images,
		List<String> amenities,
		String description,
		boolean verified,
		BigDecimal discount,
		boolean indoor,
		Set<String> eventTypes,
		PricingEstimate priceEstimate, String country) {
}
