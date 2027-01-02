package com.venuelookup.users.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import com.venuelookup.common.persistence.BaseEntity;

@Entity
@Table(name = "users")
public class User extends BaseEntity {

	@Email
	@NotBlank
	@Column(nullable = false, length = 320)
	private String email;

	@NotBlank
	@Size(max = 120)
	@Column(name = "display_name", nullable = false, length = 120)
	private String displayName;

	@Column(name = "password_hash", length = 255)
	private String passwordHash;

	@Column(name = "credential_version", nullable = false)
	private java.util.UUID credentialVersion = java.util.UUID.randomUUID();

	@jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
	@Column(nullable = false, length = 16)
	private UserRole role;

	protected User() {
	}

	public User(String email, String displayName, String passwordHash, UserRole role) {
		this.email = email;
		this.displayName = displayName;
		this.passwordHash = passwordHash;
		this.role = role;
	}

	public String getEmail() {
		return email;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public UserRole getRole() {
		return role;
	}

	public java.util.UUID getCredentialVersion() { return credentialVersion; }

	public void setPasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
		this.credentialVersion = java.util.UUID.randomUUID();
	}

	public void setRole(UserRole role) {
		this.role = role;
	}
}
