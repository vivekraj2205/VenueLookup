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

	protected User() {
	}

	public User(String email, String displayName) {
		this.email = email;
		this.displayName = displayName;
	}

	public String getEmail() {
		return email;
	}

	public String getDisplayName() {
		return displayName;
	}
}
