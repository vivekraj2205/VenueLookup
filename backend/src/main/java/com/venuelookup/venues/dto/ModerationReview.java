package com.venuelookup.venues.dto;

import java.util.UUID;
import jakarta.validation.constraints.*;
import com.venuelookup.venues.entity.VenueStatus;

/** Exact pending listing snapshot. A decision is invalid after any owner edit. */
public final class ModerationReview {
    private ModerationReview() {}
    public enum Outcome { APPROVE, REJECT }
    public record Snapshot(VenueResponse venue, VenueStatus status, UUID ownerProfileId,
            String businessName, String revision) {}
    public record Decision(@NotBlank @Pattern(regexp="[0-9a-f]{64}") String expectedRevision,
            @NotNull Outcome outcome, @Size(max=1000) String reason,
            @NotNull @AssertTrue Boolean independentlyReviewed) {}
}
