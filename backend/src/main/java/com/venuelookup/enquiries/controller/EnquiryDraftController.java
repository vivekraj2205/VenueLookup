package com.venuelookup.enquiries.controller;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.venuelookup.enquiries.dto.EnquiryDraftRequest;
import com.venuelookup.enquiries.dto.EnquiryDraftResponse;
import com.venuelookup.enquiries.service.EnquiryDraftService;

@RestController
@RequestMapping("/api/v1/enquiry-draft")
@PreAuthorize("hasRole('CUSTOMER')")
public class EnquiryDraftController {

	private final EnquiryDraftService service;

	public EnquiryDraftController(EnquiryDraftService service) {
		this.service = service;
	}

	@GetMapping
	public ResponseEntity<EnquiryDraftResponse> get(@AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.of(service.find(UUID.fromString(jwt.getSubject())));
	}

	@PutMapping
	public EnquiryDraftResponse save(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody EnquiryDraftRequest request) {
		return service.save(UUID.fromString(jwt.getSubject()), request);
	}

	@DeleteMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal Jwt jwt) {
		service.delete(UUID.fromString(jwt.getSubject()));
	}
}
