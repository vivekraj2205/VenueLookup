package com.venuelookup.venues.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record ImageOrderRequest(@NotEmpty List<@NotNull UUID> imageIds) {
}
