package com.venuelookup.enquiries.controller;

import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import com.venuelookup.enquiries.dto.OwnerReviewShare.*;
import com.venuelookup.enquiries.service.OwnerReviewService;

@RestController
public class OwnerReviewController {
    private final OwnerReviewService service;
    public OwnerReviewController(OwnerReviewService service) { this.service=service; }
    private static UUID actor(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }

    @PutMapping("/api/v1/admin/venues/{venue}/enquiry-owner-verification")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void verify(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID venue,@Valid @RequestBody Verification request) {
        service.verify(actor(jwt),venue,request);
    }
    @DeleteMapping("/api/v1/admin/venues/{venue}/enquiry-owner-verification")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void revokeVerification(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID venue) {
        service.revokeVerification(actor(jwt),venue);
    }
    @GetMapping("/api/v1/enquiry-review/{reference}/owner-sharing")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Recipient> recipient(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID reference) {
        return ResponseEntity.of(service.recipient(actor(jwt),reference));
    }
    @PutMapping("/api/v1/enquiry-review/{reference}/owner-sharing")
    @PreAuthorize("hasRole('CUSTOMER')")
    public Recipient share(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID reference,@Valid @RequestBody Consent consent) {
        return service.share(actor(jwt),reference,consent);
    }
    @DeleteMapping("/api/v1/enquiry-review/{reference}/owner-sharing")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('CUSTOMER')")
    public void revokeShare(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID reference) {
        service.revokeShare(actor(jwt),reference);
    }
    @GetMapping("/api/v1/owner/enquiry-reviews")
    @PreAuthorize("hasRole('OWNER')")
    public List<OwnerEvent> list(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="25") @Min(1) @Max(50) int size,
        @RequestParam(defaultValue="0") @Min(0) @Max(1000) int page) {
        return service.list(actor(jwt),size,page);
    }
}
