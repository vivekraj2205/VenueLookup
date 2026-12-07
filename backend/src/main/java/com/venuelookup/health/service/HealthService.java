package com.venuelookup.health.service;

import org.springframework.boot.health.actuate.endpoint.HealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.stereotype.Service;

import com.venuelookup.health.dto.HealthResponse;

@Service
public class HealthService {

	private final HealthEndpoint healthEndpoint;

	public HealthService(HealthEndpoint healthEndpoint) {
		this.healthEndpoint = healthEndpoint;
	}

	public HealthResponse getHealth() {
		HealthDescriptor health = healthEndpoint.health();
		return new HealthResponse(health.getStatus().getCode(), "VenueLookup API");
	}
}
