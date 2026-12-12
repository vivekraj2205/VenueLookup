package com.venuelookup.venues.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VenueRejectionRequest(
		@NotBlank @Size(max = 1000) String reason) {
}
