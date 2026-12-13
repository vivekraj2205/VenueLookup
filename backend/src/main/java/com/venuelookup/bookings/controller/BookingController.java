package com.venuelookup.bookings.controller;

import java.util.UUID;

import jakarta.validation.Valid;

import io.swagger.v3.oas.annotations.Operation;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.venuelookup.bookings.dto.BookingResponse;
import com.venuelookup.bookings.dto.BookingSubmissionRequest;
import com.venuelookup.bookings.service.BookingService;

@RestController
@RequestMapping("/api/v1/bookings")
public class BookingController {

	private final BookingService bookingService;

	public BookingController(BookingService bookingService) {
		this.bookingService = bookingService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasRole('CUSTOMER')")
	@Operation(summary = "Submit a venue booking request", description = "Creates a pending request and server-calculated estimate.")
	public BookingResponse submit(
			@AuthenticationPrincipal Jwt jwt,
			@Valid @org.springframework.web.bind.annotation.RequestBody BookingSubmissionRequest request) {
		return bookingService.submit(UUID.fromString(jwt.getSubject()), request);
	}
}
