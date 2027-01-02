package com.venuelookup.venues.dto;

import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

public record ReviewedFitUpdate(
        @NotNull @Valid Listing expectedListing,
        UUID expectedRevision,
        @NotNull Boolean independentlyReviewed,
        @NotNull Boolean withdraw,
        @Valid VenueFitFacts facts) {
    public record Listing(@NotNull UUID ownerProfileId, UUID verifiedRecipientId,
                          @NotBlank @Size(max=160) String name,
                          @NotBlank @Size(max=512) String address,
                          @NotBlank @Size(max=100) String city,
                          @NotBlank @Pattern(regexp="[A-Z]{2}") String state,
                          @Positive int generalCapacity,
                          @NotBlank @Size(max=40) String updatedAt, @Pattern(regexp="US") String country) {}
    public record Snapshot(Listing listing, UUID revision, VenueFitFacts facts) {}
}
