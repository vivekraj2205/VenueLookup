package com.venuelookup.users.controller;

import com.venuelookup.users.service.PilotCustomerRecovery;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("pilot")
@RequestMapping("/api/v1/auth")
public class PilotRecoveryController {
    private final PilotCustomerRecovery recovery;
    public PilotRecoveryController(PilotCustomerRecovery recovery) { this.recovery = recovery; }

    @PostMapping("/recover")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void recover(@Valid @RequestBody RecoveryRequest request) {
        recovery.reset(request.code(), request.newPassword());
    }

    public record RecoveryRequest(@NotBlank @Size(max=64) String code,
                                  @NotBlank @Size(min=12,max=72) String newPassword) {}
}
