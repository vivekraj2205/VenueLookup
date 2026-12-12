package com.venuelookup.users.dto;

import java.util.UUID;

import com.venuelookup.users.entity.UserRole;

public record UserResponse(UUID id, String email, String displayName, UserRole role) {
}
