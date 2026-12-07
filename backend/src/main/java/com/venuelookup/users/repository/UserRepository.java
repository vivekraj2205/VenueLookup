package com.venuelookup.users.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.venuelookup.users.entity.User;

public interface UserRepository extends JpaRepository<User, UUID> {
}
