package com.venuelookup.users.service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import jakarta.transaction.Transactional;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.venuelookup.users.config.AdminBootstrapProperties;
import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.repository.UserRepository;

@Component
public class AdminBootstrapRunner implements ApplicationRunner {

	private final AdminBootstrapProperties properties;
	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;

	public AdminBootstrapRunner(
			AdminBootstrapProperties properties,
			UserRepository userRepository,
			PasswordEncoder passwordEncoder) {
		this.properties = properties;
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments arguments) {
		boolean hasEmail = hasText(properties.email());
		boolean hasPassword = hasText(properties.password());
		if (!hasEmail && !hasPassword) {
			return;
		}
		if (!hasEmail || !hasPassword) {
			throw new IllegalStateException("Initial admin email and password must both be configured");
		}
		validateCredentials(properties.email(), properties.password());

		String email = properties.email().trim().toLowerCase(Locale.ROOT);
		User admin = userRepository.findByEmailIgnoreCase(email).orElse(null);
		if (admin != null && admin.getRole() != UserRole.ADMIN) {
			throw new IllegalStateException("Initial admin email belongs to a non-admin account");
		}
		if (admin != null && admin.getPasswordHash() != null
				&& passwordEncoder.matches(properties.password(), admin.getPasswordHash())) {
			return;
		}
		if (admin == null) {
			admin = new User(email, normalizedDisplayName(), passwordEncoder.encode(properties.password()), UserRole.ADMIN);
		}
		else {
			admin.setPasswordHash(passwordEncoder.encode(properties.password()));
		}
		userRepository.save(admin);
	}

	private void validateCredentials(String email, String password) {
		if (!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
			throw new IllegalStateException("Initial admin email is invalid");
		}
		if (password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
			throw new IllegalStateException("Initial admin password must be 12 to 72 UTF-8 bytes");
		}
	}

	private String normalizedDisplayName() {
		return hasText(properties.displayName()) ? properties.displayName().trim() : "Platform Admin";
	}

	private boolean hasText(String value) {
		return value != null && !value.isBlank();
	}
}
