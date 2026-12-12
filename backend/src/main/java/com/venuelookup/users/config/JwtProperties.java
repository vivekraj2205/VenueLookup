package com.venuelookup.users.config;

import java.time.Duration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.security.jwt")
public record JwtProperties(
		@NotBlank String secretBase64,
		@NotBlank String issuer,
		@NotNull Duration accessTokenTtl) {
}
