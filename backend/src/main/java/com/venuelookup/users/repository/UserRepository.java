package com.venuelookup.users.repository;

import java.util.UUID;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;

public interface UserRepository extends JpaRepository<User, UUID> {

	Optional<User> findByEmailIgnoreCase(String email);

	boolean existsByEmailIgnoreCase(String email);

    boolean existsByIdAndRoleAndCredentialVersion(UUID id, UserRole role, UUID credentialVersion);
}
