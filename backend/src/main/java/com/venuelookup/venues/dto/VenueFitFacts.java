package com.venuelookup.venues.dto;

import java.time.LocalDate;

public record VenueFitFacts(
		Integer banquetCapacity, Integer standingCapacity, String capacitySourceUrl,
		String outsideCateringPolicy, String cateringSourceUrl, String cateringConditions, LocalDate reviewedOn) {
}
