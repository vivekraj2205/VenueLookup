package com.venuelookup.venues.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.venuelookup.venues.dto.VenueFitFacts;
import com.venuelookup.venues.service.VenueFitFactsService;

@RestController
public class VenueFitFactsController {

	private final VenueFitFactsService service;

	public VenueFitFactsController(VenueFitFactsService service) {
		this.service = service;
	}

	@GetMapping("/api/v1/venues/{id}/fit-facts")
	public ResponseEntity<VenueFitFacts> get(@PathVariable UUID id) {
		return ResponseEntity.of(service.find(id));
	}
}
