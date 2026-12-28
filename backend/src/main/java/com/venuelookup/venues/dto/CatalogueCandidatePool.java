package com.venuelookup.venues.dto;

import java.util.List;

/** Bounded eligible pool for optional relevance ranking. Candidate text is a public listing claim, not verified fit. */
public record CatalogueCandidatePool(List<Candidate> candidates, boolean truncated) {
    public record Candidate(CatalogueMatch match, String relevanceText, Embedding embedding) {}
    public record Embedding(String model, String textSha256, String vector) {}
}
