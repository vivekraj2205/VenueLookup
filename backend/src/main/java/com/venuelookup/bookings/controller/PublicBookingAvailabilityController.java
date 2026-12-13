package com.venuelookup.bookings.controller;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.venuelookup.bookings.dto.BookingAvailabilityResponse;
import com.venuelookup.bookings.service.BookingAvailabilityService;

@RestController
@RequestMapping("/api/v1/venues")
public class PublicBookingAvailabilityController {

	private final BookingAvailabilityService availabilityService;

	public PublicBookingAvailabilityController(BookingAvailabilityService availabilityService) {
		this.availabilityService = availabilityService;
	}

	@GetMapping("/{id}/availability")
	@Operation(summary = "Get accepted booking time ranges for an approved venue")
	public BookingAvailabilityResponse availability(
			@PathVariable UUID id,
			@Parameter(description = "First date, inclusive", example = "2026-07-01") @RequestParam LocalDate from,
			@Parameter(description = "Last date, inclusive; range cannot exceed 31 calendar days", example = "2026-07-31")
			@RequestParam LocalDate to) {
		return availabilityService.availability(id, from, to);
	}
}
