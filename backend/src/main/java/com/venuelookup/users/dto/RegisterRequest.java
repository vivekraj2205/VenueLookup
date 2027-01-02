package com.venuelookup.users.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.venuelookup.users.entity.UserRole;

public record RegisterRequest(
		@NotBlank @Email @Size(max = 320) String email,
		@NotBlank @Size(min = 12, max = 72) String password,
		@NotBlank @Size(max = 120) String displayName,
		@NotNull UserRole role,
		@Size(max = 160) String businessName,
		@Size(max = 32) String phoneNumber,
		@Size(max = 64) String invitationCode) {
}
