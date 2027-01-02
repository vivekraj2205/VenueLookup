package com.venuelookup.venues.service;

import java.util.Set;

/** Explicit US market only: no inference from the ambiguous two-letter legacy state field. */
public final class UsMarket {
    private static final Set<String> STATES = Set.of("AL", "AK", "AZ", "AR", "CA", "CO", "CT", "DE", "DC", "FL", "GA", "HI", "ID", "IL", "IN", "IA", "KS", "KY", "LA", "ME", "MD", "MA", "MI", "MN", "MS", "MO", "MT", "NE", "NV", "NH", "NJ", "NM", "NY", "NC", "ND", "OH", "OK", "OR", "PA", "RI", "SC", "SD", "TN", "TX", "UT", "VT", "VA", "WA", "WV", "WI", "WY");
    private UsMarket() {}
    public static boolean isState(String state) { return state != null && STATES.contains(state); }
    public static String validateState(String state) {
        if(!isState(state)) throw new InvalidVenueSearchException("state","unsupported_value","Select a valid US state or DC.");
        return state;
    }
}
