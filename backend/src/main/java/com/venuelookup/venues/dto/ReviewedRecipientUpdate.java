package com.venuelookup.venues.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import com.venuelookup.venues.dto.ReviewedFitUpdate.Listing;

public record ReviewedRecipientUpdate(@NotNull @Valid Listing expectedListing,
        @NotNull @AssertTrue Boolean independentlyReviewed, @NotNull Boolean revoke) {}
