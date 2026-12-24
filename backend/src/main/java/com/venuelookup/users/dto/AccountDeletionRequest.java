package com.venuelookup.users.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AccountDeletionRequest(
        @NotBlank @Size(max=256) String password,
        @NotNull @AssertTrue Boolean confirmPermanentDeletion) {}
