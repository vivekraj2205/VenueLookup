package com.venuelookup.users.controller;

import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import com.venuelookup.users.dto.AccountDeletionRequest;
import com.venuelookup.users.service.CustomerDeletionService;

@RestController
public class CustomerAccountController {
    private final CustomerDeletionService service;
    public CustomerAccountController(CustomerDeletionService service) { this.service=service; }

    @PostMapping("/api/v1/auth/me/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('CUSTOMER')")
    public void delete(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AccountDeletionRequest body,
            HttpServletRequest request) {
        service.delete(UUID.fromString(jwt.getSubject()),body,request.getRemoteAddr());
    }
}
