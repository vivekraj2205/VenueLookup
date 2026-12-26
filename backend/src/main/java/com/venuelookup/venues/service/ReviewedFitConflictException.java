package com.venuelookup.venues.service;

public final class ReviewedFitConflictException extends RuntimeException {
    public ReviewedFitConflictException() {
        super("The approved listing, verified recipient, or reviewed facts changed. Inspect the current mapping before retrying.");
    }
}
