package com.venuelookup.venues.dto;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.venuelookup.venues.entity.PricingUnit;

public record VenueWriteRequest(
		@NotBlank @Size(max = 160) String name,
		@NotBlank @Size(max = 80) String type,
		@NotBlank @Size(max = 512) String address,
		@NotBlank @Size(max = 100) String city,
		@NotBlank @Pattern(regexp = "[A-Za-z]{2}") String state,
		@NotBlank @Size(max = 4000) String description,
		@NotNull PricingUnit pricing,
		@NotNull @DecimalMin("0.01") @DecimalMax("9999999999.99") BigDecimal price,
		@NotNull @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal discount,
		@Min(1) int capacity,
		@NotNull Boolean indoor,
		@NotEmpty @Size(max = 8) List<@NotBlank @Size(max = 32) String> eventTypes,
		@Size(max = 11) List<@NotBlank @Size(max = 100) String> amenities,
        @Pattern(regexp = "US") String country) {
}
