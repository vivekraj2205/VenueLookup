package com.venuelookup.users.service;

import java.util.UUID;

import jakarta.transaction.Transactional;

import org.springframework.stereotype.Service;

import com.venuelookup.users.entity.VenueOwnerProfile;
import com.venuelookup.users.repository.VenueOwnerProfileRepository;

@Service
public class OwnerProfileService {

	private final VenueOwnerProfileRepository repository;

	public OwnerProfileService(VenueOwnerProfileRepository repository) {
		this.repository = repository;
	}

	@Transactional
	public VenueOwnerProfile requireForUser(UUID userId) {
		return repository.findByUser_Id(userId).orElseThrow(OwnerProfileNotFoundException::new);
	}
}
