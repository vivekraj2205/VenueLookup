package com.venuelookup.venues.dto;

import java.time.LocalDate;
import java.math.BigDecimal;

/** A lower bound applicable to every event at the listing, never an all-in quote. */
public record VenueBudgetFloor(BigDecimal minimumTotalUsdCents, String currency, String sourceUrl, LocalDate reviewedOn) {}
