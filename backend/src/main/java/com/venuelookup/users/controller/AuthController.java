package com.venuelookup.users.controller;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletRequest;

import com.venuelookup.users.dto.AuthResponse;
import com.venuelookup.users.dto.LoginRequest;
import com.venuelookup.users.dto.RegisterRequest;
import com.venuelookup.users.dto.UserResponse;
import com.venuelookup.users.service.AuthService;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final AuthService authService;

	public AuthController(AuthService authService) {
		this.authService = authService;
	}

	@PostMapping("/register")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("permitAll()")
	public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
		return authService.register(request);
	}

	@PostMapping("/login")
	@PreAuthorize("permitAll()")
	public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
		return authService.login(request, servletRequest.getRemoteAddr());
	}

	@GetMapping("/me")
	@PreAuthorize("isAuthenticated()")
	public UserResponse currentUser(@AuthenticationPrincipal Jwt jwt) {
		return authService.getCurrentUser(UUID.fromString(jwt.getSubject()));
	}
}
