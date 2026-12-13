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
import com.venuelookup.bookings.dto.BookingDecisionRequest;
import com.venuelookup.bookings.dto.BookingSubmissionRequest;
import com.venuelookup.bookings.entity.BookingStatus;
import com.venuelookup.bookings.service.BookingDecisionService;
import com.venuelookup.bookings.service.BookingService;

@RestController
@RequestMapping("/api/v1/bookings")
public class BookingController {

	private final BookingService bookingService;
	private final BookingDecisionService bookingDecisionService;

	public BookingController(BookingService bookingService, BookingDecisionService bookingDecisionService) {
		this.bookingService = bookingService;
		this.bookingDecisionService = bookingDecisionService;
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

	@PostMapping("/{id}/accept")
	@PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
	@Operation(summary = "Accept a pending booking request")
	public BookingResponse accept(
			@AuthenticationPrincipal Jwt jwt,
			@org.springframework.web.bind.annotation.PathVariable UUID id,
			@org.springframework.web.bind.annotation.RequestBody(required = false) BookingDecisionRequest request) {
		UUID actorId = UUID.fromString(jwt.getSubject());
		bookingDecisionService.decide(actorId, id, BookingStatus.ACCEPTED, reason(request));
		return bookingService.response(id, actorId);
	}

	@PostMapping("/{id}/reject")
	@PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
	@Operation(summary = "Reject a pending booking request")
	public BookingResponse reject(
			@AuthenticationPrincipal Jwt jwt,
			@org.springframework.web.bind.annotation.PathVariable UUID id,
			@Valid @org.springframework.web.bind.annotation.RequestBody(required = false) BookingDecisionRequest request) {
		UUID actorId = UUID.fromString(jwt.getSubject());
		bookingDecisionService.decide(actorId, id, BookingStatus.REJECTED, reason(request));
		return bookingService.response(id, actorId);
	}

	@PostMapping("/{id}/cancel")
	@PreAuthorize("hasAnyRole('CUSTOMER', 'ADMIN')")
	@Operation(summary = "Cancel a booking request allowed by the status matrix")
	public BookingResponse cancel(
			@AuthenticationPrincipal Jwt jwt,
			@org.springframework.web.bind.annotation.PathVariable UUID id,
			@Valid @org.springframework.web.bind.annotation.RequestBody(required = false) BookingDecisionRequest request) {
		UUID actorId = UUID.fromString(jwt.getSubject());
		bookingDecisionService.decide(actorId, id, BookingStatus.CANCELLED, reason(request));
		return bookingService.response(id, actorId);
	}

	@PostMapping("/{id}/complete")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Mark an accepted booking as completed")
	public BookingResponse complete(
			@AuthenticationPrincipal Jwt jwt,
			@org.springframework.web.bind.annotation.PathVariable UUID id,
			@Valid @org.springframework.web.bind.annotation.RequestBody(required = false) BookingDecisionRequest request) {
		UUID actorId = UUID.fromString(jwt.getSubject());
		bookingDecisionService.decide(actorId, id, BookingStatus.COMPLETED, reason(request));
		return bookingService.response(id, actorId);
	}

	private String reason(BookingDecisionRequest request) {
		return request == null ? null : request.reason();
	}
}
