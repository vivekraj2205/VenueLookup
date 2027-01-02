package com.venuelookup.venues.controller;

import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import com.venuelookup.venues.dto.ReviewedFitUpdate;
import com.venuelookup.venues.dto.ReviewedFitUpdate.Snapshot;
import com.venuelookup.venues.service.ReviewedFitService;

@RestController
@RequestMapping("/api/v1/admin/venues/{venueId}/fit-facts")
@PreAuthorize("hasRole('ADMIN')")
public class ReviewedFitController {
    private final ReviewedFitService service;
    public ReviewedFitController(ReviewedFitService service){this.service=service;}
    @GetMapping
    public Snapshot inspect(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID venueId){
        return service.inspect(UUID.fromString(jwt.getSubject()),venueId);
    }
    @PutMapping("/recipient")
    public Snapshot recipient(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID venueId,
            @Valid @RequestBody com.venuelookup.venues.dto.ReviewedRecipientUpdate request){
        return service.changeRecipient(UUID.fromString(jwt.getSubject()),venueId,request);
    }
    @PutMapping
    public Snapshot update(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID venueId,@Valid @RequestBody ReviewedFitUpdate request){
        return service.update(UUID.fromString(jwt.getSubject()),venueId,request);
    }
}
