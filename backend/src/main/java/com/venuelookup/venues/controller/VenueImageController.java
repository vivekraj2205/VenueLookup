package com.venuelookup.venues.controller;

import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.venuelookup.venues.service.VenueImageAccessService;

@RestController
@RequestMapping("/api/v1/images")
public class VenueImageController {
    private final VenueImageAccessService access;

    public VenueImageController(VenueImageAccessService access) {
        this.access = access;
    }

    @GetMapping("/{storageKey}")
    public ResponseEntity<byte[]> getImage(@PathVariable String storageKey,
            @AuthenticationPrincipal Jwt jwt, Authentication authentication) {
        boolean owner = hasRole(authentication, "ROLE_OWNER");
        boolean admin = hasRole(authentication, "ROLE_ADMIN");
        var image = access.read(storageKey, owner && jwt != null ? UUID.fromString(jwt.getSubject()) : null,
                admin && jwt != null);
        // Use the controlled storage key, rather than object metadata, for the media type.
        return ResponseEntity.ok()
                .contentType(storageKey.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.noStore())
                .body(image.bytes());
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> role.equals(authority.getAuthority()));
    }
}
