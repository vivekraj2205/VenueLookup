package com.venuelookup.venues.dto;

import java.util.UUID;

public record OwnerImageResponse(UUID id, String url, String altText, int displayOrder) {
}
