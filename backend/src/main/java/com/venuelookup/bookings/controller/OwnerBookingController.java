package com.venuelookup.bookings.controller;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.venuelookup.bookings.dto.BookingResponse;
import com.venuelookup.bookings.entity.BookingStatus;
import com.venuelookup.bookings.service.BookingReadService;
import com.venuelookup.venues.dto.PageEnvelope;

@RestController
@RequestMapping("/api/v1/owner/bookings")
@PreAuthorize("hasRole('OWNER')")
public class OwnerBookingController {

	private final BookingReadService bookingReadService;

	public OwnerBookingController(BookingReadService bookingReadService) {
		this.bookingReadService = bookingReadService;
	}

	@GetMapping
	@Operation(summary = "List bookings for the authenticated venue owner")
	public PageEnvelope<BookingResponse> list(
			@AuthenticationPrincipal Jwt jwt,
			@Parameter(description = "Optional booking status") @RequestParam(required = false) BookingStatus status,
			@Parameter(description = "Optional venue UUID") @RequestParam(required = false) UUID venueId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return bookingReadService.owner(UUID.fromString(jwt.getSubject()), status, venueId, page, size);
	}
}
