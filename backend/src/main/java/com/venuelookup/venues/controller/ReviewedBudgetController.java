package com.venuelookup.venues.controller;

import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import com.venuelookup.venues.dto.ReviewedBudgetUpdate;
import com.venuelookup.venues.dto.ReviewedBudgetUpdate.Snapshot;
import com.venuelookup.venues.service.ReviewedBudgetService;

@RestController
@RequestMapping("/api/v1/admin/venues/{venueId}/budget-floor")
@PreAuthorize("hasRole('ADMIN')")
public class ReviewedBudgetController {
    private final ReviewedBudgetService service;
    public ReviewedBudgetController(ReviewedBudgetService service){this.service=service;}
    @GetMapping
    public Snapshot inspect(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID venueId){
        return service.inspect(UUID.fromString(jwt.getSubject()),venueId);
    }
    @PutMapping
    public Snapshot update(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID venueId,@Valid @RequestBody ReviewedBudgetUpdate request){
        return service.update(UUID.fromString(jwt.getSubject()),venueId,request);
    }
}
