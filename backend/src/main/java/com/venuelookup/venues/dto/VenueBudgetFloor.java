package com.venuelookup.venues.dto;

import java.time.LocalDate;

/** A lower bound applicable to every event at the listing, never an all-in quote. */
public record VenueBudgetFloor(Long minimumTotalInr, String sourceUrl, LocalDate reviewedOn) {}
