package com.venuelookup.enquiries.dto;

import jakarta.validation.constraints.NotNull;

/** No free-form notes are accepted; the internal outcome never contacts a venue. */
public record EnquiryReviewDecision(@NotNull Outcome outcome) {
    public enum Outcome { CHECKED, NEEDS_CONFIRMATION }
}
