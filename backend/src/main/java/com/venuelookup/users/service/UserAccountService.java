package com.venuelookup.users.service;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.venuelookup.users.entity.User;
import com.venuelookup.users.repository.UserRepository;

@Service
public class UserAccountService {

	private final UserRepository userRepository;

	public UserAccountService(UserRepository userRepository) {
		this.userRepository = userRepository;
	}

	public User requireById(UUID userId) {
		return userRepository.findById(userId).orElseThrow(UserNotFoundException::new);
	}
}
