package com.venuelookup.users.dto;

public record AuthResponse(
		UserResponse user,
		String accessToken,
		String tokenType,
		long expiresInSeconds) {
}
