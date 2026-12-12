package com.venuelookup.users.service;

import java.util.UUID;
import java.util.Locale;
import java.util.Optional;

import jakarta.transaction.Transactional;

import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.entity.VenueOwnerProfile;
import com.venuelookup.users.repository.UserRepository;
import com.venuelookup.users.repository.VenueOwnerProfileRepository;

@Service
public class UserAccountService {

	private final UserRepository userRepository;
	private final VenueOwnerProfileRepository ownerProfileRepository;
	private final PasswordEncoder passwordEncoder;

	public UserAccountService(
			UserRepository userRepository,
			VenueOwnerProfileRepository ownerProfileRepository,
			PasswordEncoder passwordEncoder) {
		this.userRepository = userRepository;
		this.ownerProfileRepository = ownerProfileRepository;
		this.passwordEncoder = passwordEncoder;
	}

	public User requireById(UUID userId) {
		return userRepository.findById(userId).orElseThrow(UserNotFoundException::new);
	}

	@Transactional
	public User ensureDevelopmentAccount(String email, String displayName, String businessName, UserRole role) {
		String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
		Optional<User> existingUser = userRepository.findByEmailIgnoreCase(normalizedEmail);
		if (existingUser.isPresent()) {
			User user = existingUser.get();
			if (user.getRole() != role) {
				throw new IllegalStateException("Development seed account has an unexpected role");
			}
			if (role == UserRole.OWNER && !ownerProfileRepository.existsByUser_Id(user.getId())) {
				ownerProfileRepository.save(new VenueOwnerProfile(user, businessName, null));
			}
			return user;
		}

		User user = userRepository.save(new User(
				normalizedEmail,
				displayName,
				passwordEncoder.encode(UUID.randomUUID().toString()),
				role));
		if (role == UserRole.OWNER) {
			ownerProfileRepository.save(new VenueOwnerProfile(user, businessName, null));
		}
		return user;
	}
}
