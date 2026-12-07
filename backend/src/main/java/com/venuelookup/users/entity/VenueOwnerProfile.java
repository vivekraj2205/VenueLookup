package com.venuelookup.users.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.venuelookup.common.persistence.BaseEntity;

@Entity
@Table(name = "venue_owner_profiles")
public class VenueOwnerProfile extends BaseEntity {

	@NotNull
	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false, unique = true)
	private User user;

	@NotBlank
	@Size(max = 160)
	@Column(name = "business_name", nullable = false, length = 160)
	private String businessName;

	@Size(max = 32)
	@Column(name = "phone_number", length = 32)
	private String phoneNumber;

	protected VenueOwnerProfile() {
	}

	public VenueOwnerProfile(User user, String businessName, String phoneNumber) {
		this.user = user;
		this.businessName = businessName;
		this.phoneNumber = phoneNumber;
	}

	public User getUser() {
		return user;
	}

	public String getBusinessName() {
		return businessName;
	}

	public String getPhoneNumber() {
		return phoneNumber;
	}
}
