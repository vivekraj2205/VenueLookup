package com.venuelookup.users.service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

import jakarta.annotation.PostConstruct;
import jakarta.transaction.Transactional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.venuelookup.users.dto.AuthResponse;
import com.venuelookup.users.dto.LoginRequest;
import com.venuelookup.users.dto.RegisterRequest;
import com.venuelookup.users.dto.UserResponse;
import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.entity.VenueOwnerProfile;
import com.venuelookup.users.repository.UserRepository;
import com.venuelookup.users.repository.VenueOwnerProfileRepository;

@Service
public class AuthService {

	private final UserRepository userRepository;
	private final VenueOwnerProfileRepository ownerProfileRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtTokenService jwtTokenService;
	private final LoginThrottle loginThrottle;
	private final PilotRegistrationInvites registrationInvites;
	private String dummyPasswordHash;

	public AuthService(
			UserRepository userRepository,
			VenueOwnerProfileRepository ownerProfileRepository,
			PasswordEncoder passwordEncoder,
			JwtTokenService jwtTokenService,
			LoginThrottle loginThrottle, PilotRegistrationInvites registrationInvites) {
		this.userRepository = userRepository;
		this.ownerProfileRepository = ownerProfileRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtTokenService = jwtTokenService;
		this.loginThrottle = loginThrottle;
		this.registrationInvites = registrationInvites;
	}

	@PostConstruct
	void initializeDummyPasswordHash() {
		dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
	}

	@Transactional
	public AuthResponse register(RegisterRequest request) {
		if (request.role() == UserRole.ADMIN) {
			throw new InvalidRegistrationException("role", "Administrator accounts cannot be self-registered");
		}
		if (request.role() == UserRole.OWNER && isBlank(request.businessName())) {
			throw new InvalidRegistrationException("businessName", "Business name is required for owner registration");
		}
		if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
			throw new InvalidRegistrationException("password", "Password must be at most 72 UTF-8 bytes");
		}

		String email = normalizeEmail(request.email());
		registrationInvites.consume(request.invitationCode(), email, request.role());
		if (userRepository.existsByEmailIgnoreCase(email)) {
			throw new EmailAlreadyRegisteredException();
		}

		User user = userRepository.save(new User(
				email,
				request.displayName().trim(),
				passwordEncoder.encode(request.password()),
				request.role()));
		if (request.role() == UserRole.OWNER) {
			ownerProfileRepository.save(new VenueOwnerProfile(
					user, request.businessName().trim(), normalizeOptional(request.phoneNumber())));
		}
		return authenticationResponse(user);
	}

	public AuthResponse login(LoginRequest request, String remoteAddress) {
		loginThrottle.checkAllowed(request.email(), remoteAddress);
		User user = userRepository.findByEmailIgnoreCase(normalizeEmail(request.email())).orElse(null);
		String hash = user == null || user.getPasswordHash() == null
				? dummyPasswordHash
				: user.getPasswordHash();
		boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
		if (user == null || user.getPasswordHash() == null || !passwordMatches) {
			loginThrottle.recordFailure(request.email(), remoteAddress);
			throw new InvalidCredentialsException();
		}
		loginThrottle.recordSuccess(request.email(), remoteAddress);
		return authenticationResponse(user);
	}

	@Transactional
	public UserResponse getCurrentUser(UUID userId) {
		User user = userRepository.findById(userId).orElseThrow(InvalidCredentialsException::new);
		return toUserResponse(user);
	}

	private AuthResponse authenticationResponse(User user) {
		JwtTokenService.IssuedAccessToken token = jwtTokenService.issue(user);
		return new AuthResponse(toUserResponse(user), token.value(), "Bearer", token.expiresInSeconds());
	}

	private UserResponse toUserResponse(User user) {
		return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole());
	}

	private String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

	private String normalizeOptional(String value) {
		return isBlank(value) ? null : value.trim();
	}

	private boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
