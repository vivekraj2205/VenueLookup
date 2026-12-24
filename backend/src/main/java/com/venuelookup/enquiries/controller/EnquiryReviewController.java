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
import com.venuelookup.enquiries.dto.EnquiryReviewRequest;
import com.venuelookup.enquiries.dto.EnquiryReviewDecision;
import com.venuelookup.enquiries.dto.EnquiryReviewResponse;
import com.venuelookup.enquiries.service.EnquiryReviewService;

@RestController
public class EnquiryReviewController {
    private final EnquiryReviewService service;
    public EnquiryReviewController(EnquiryReviewService service) { this.service = service; }

    @GetMapping("/api/v1/enquiry-review")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<EnquiryReviewResponse> active(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.of(service.active(UUID.fromString(jwt.getSubject())));
    }

    @PostMapping("/api/v1/enquiry-review")
    @PreAuthorize("hasRole('CUSTOMER')")
    public EnquiryReviewResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody EnquiryReviewRequest request) {
        return service.create(UUID.fromString(jwt.getSubject()), request);
    }

    @DeleteMapping("/api/v1/enquiry-review/{reference}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('CUSTOMER')")
    public void withdraw(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID reference) {
        service.withdraw(UUID.fromString(jwt.getSubject()), reference);
    }

    @PostMapping("/api/v1/admin/enquiry-reviews/{reference}/decision")
    @PreAuthorize("hasRole('ADMIN')")
    public EnquiryReviewResponse decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID reference,
            @Valid @RequestBody EnquiryReviewDecision decision) {
        return service.decide(UUID.fromString(jwt.getSubject()), reference, decision.outcome());
    }

    @GetMapping("/api/v1/admin/enquiry-reviews")
    @PreAuthorize("hasRole('ADMIN')")
    public List<EnquiryReviewResponse> queue(@RequestParam(defaultValue="25") @Min(1) @Max(50) int size,
            @RequestParam(defaultValue="0") @Min(0) @Max(1000) int page) {
        return service.queue(size, page);
    }
}
