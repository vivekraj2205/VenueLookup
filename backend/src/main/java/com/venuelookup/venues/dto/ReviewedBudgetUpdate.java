package com.venuelookup.venues.dto;

import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import com.venuelookup.venues.dto.ReviewedFitUpdate.Listing;

public record ReviewedBudgetUpdate(@NotNull @Valid Listing expectedListing, UUID expectedRevision,
        @NotNull Boolean independentlyReviewed, @NotNull Boolean withdraw, VenueBudgetFloor floor) {
    public record Snapshot(Listing listing, UUID revision, VenueBudgetFloor floor) {}
}
