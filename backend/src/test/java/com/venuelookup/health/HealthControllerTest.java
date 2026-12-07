package com.venuelookup.health;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.venuelookup.health.controller.HealthController;
import com.venuelookup.health.dto.HealthResponse;
import com.venuelookup.health.service.HealthService;

@ExtendWith(MockitoExtension.class)
class HealthControllerTest {

	@Mock
	private HealthService healthService;

	@InjectMocks
	private HealthController healthController;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.standaloneSetup(healthController).build();
	}

	@Test
	void returnsOkWhenHealthIsUp() throws Exception {
		when(healthService.getHealth()).thenReturn(new HealthResponse("UP", "VenueLookup API"));

		mockMvc.perform(get("/api/v1/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.service").value("VenueLookup API"));
	}

	@Test
	void returnsServiceUnavailableWhenHealthIsDown() throws Exception {
		when(healthService.getHealth()).thenReturn(new HealthResponse("DOWN", "VenueLookup API"));

		mockMvc.perform(get("/api/v1/health"))
				.andExpect(status().isServiceUnavailable());
	}
}
