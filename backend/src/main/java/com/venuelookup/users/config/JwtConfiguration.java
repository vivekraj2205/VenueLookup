package com.venuelookup.users.config;

import java.util.Base64;
import java.util.UUID;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.repository.UserRepository;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

@Configuration
public class JwtConfiguration {

	@Bean
	SecretKey jwtSecretKey(JwtProperties properties) {
		byte[] key;
		try {
			key = Base64.getDecoder().decode(properties.secretBase64());
		}
		catch (IllegalArgumentException exception) {
			throw new IllegalStateException("JWT_SECRET_BASE64 must be valid base64", exception);
		}
		if (key.length < 32) {
			throw new IllegalStateException("JWT_SECRET_BASE64 must decode to at least 32 bytes");
		}
		return new SecretKeySpec(key, "HmacSHA256");
	}

	@Bean
	JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
		return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
	}

	@Bean
	JwtDecoder jwtDecoder(SecretKey jwtSecretKey, JwtProperties properties, UserRepository users) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSecretKey)
				.macAlgorithm(MacAlgorithm.HS256)
				.build();
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.issuer()), token -> {
                    // A deleted account or changed role invalidates even an unexpired signed JWT.
                    try {
                        var roles = token.getClaimAsStringList("roles");
                        if (roles != null && roles.size() == 1 &&
                                users.existsByIdAndRoleAndCredentialVersion(UUID.fromString(token.getSubject()), UserRole.valueOf(roles.getFirst()),
                                        UUID.fromString(token.getClaimAsString("credential_version")))) {
                            return OAuth2TokenValidatorResult.success();
                        }
                    } catch (IllegalArgumentException | NullPointerException invalid) {
                        // Malformed identity is denied without inspecting other user records.
                    }
                    return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Account unavailable", null));
                }));
		return decoder;
	}
}
