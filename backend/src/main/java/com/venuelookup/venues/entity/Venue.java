package com.venuelookup.venues.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Formula;

import com.venuelookup.common.persistence.BaseEntity;
import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.VenueOwnerProfile;

@Entity
@Table(name = "venues")
public class Venue extends BaseEntity {

	@NotNull
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "owner_profile_id", nullable = false)
	private VenueOwnerProfile ownerProfile;

	@NotBlank
	@Size(max = 160)
	@Column(nullable = false, length = 160)
	private String name;

	@NotBlank
	@Size(max = 80)
	@Column(name = "venue_type", nullable = false, length = 80)
	private String venueType;

	@NotBlank
	@Size(max = 512)
	@Column(name = "street_address", nullable = false, length = 512)
	private String streetAddress;

	@NotBlank
	@Size(max = 100)
	@Column(nullable = false, length = 100)
	private String city;

	@NotBlank
	@Pattern(regexp = "[A-Z]{2}")
	@Column(name = "state_code", nullable = false, length = 2)
	private String stateCode;

    @Column(name = "country_code", length = 2)
    private String countryCode;

    public String getCountryCode() { return countryCode; }
    public void setCountryCode(String countryCode) {
        if (!java.util.Objects.equals(this.countryCode, countryCode)) markMaterialEdit();
        this.countryCode = countryCode;
    }

	@NotBlank
	@Size(max = 4000)
	@Column(nullable = false, length = 4000)
	private String description;

	@NotNull
	@Enumerated(EnumType.STRING)
	@Column(name = "pricing_unit", nullable = false, length = 10)
	private PricingUnit pricingUnit;

	@NotNull
	@DecimalMin("0.01")
	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal price;

	@NotNull
	@DecimalMin("0.00")
	@DecimalMax("100.00")
	@Column(name = "discount_percent", nullable = false, precision = 5, scale = 2)
	private BigDecimal discountPercent = BigDecimal.ZERO;

	@Min(1)
	@Column(nullable = false)
	private int capacity;

	@Column(nullable = false)
	private boolean indoor;

	@Column(nullable = false)
	private boolean verified;

	@ElementCollection(fetch = FetchType.LAZY)
	@CollectionTable(name = "venue_event_types", joinColumns = @JoinColumn(name = "venue_id"))
	@Column(name = "event_type", nullable = false, length = 32)
	@Convert(converter = VenueEventTypeConverter.class)
	@BatchSize(size = 50)
	private Set<VenueEventType> eventTypes = EnumSet.noneOf(VenueEventType.class);

	@Formula("""
			(case when pricing_unit = 'HOUR' then round(price * 4) else price end
			 + 85
			 + round((case when pricing_unit = 'HOUR' then round(price * 4) else price end) * 0.08)
			 - round((case when pricing_unit = 'HOUR' then round(price * 4) else price end) * discount_percent / 100))
			""")
	private BigDecimal estimatedBookingCost;

	@NotNull
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private VenueStatus status = VenueStatus.PENDING;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "reviewed_by")
	private User reviewedBy;

	@Column(name = "reviewed_at")
	private Instant reviewedAt;

	@Size(max = 1000)
	@Column(name = "rejection_reason", length = 1000)
	private String rejectionReason;

	protected Venue() {
	}

	public Venue(
			VenueOwnerProfile ownerProfile,
			String name,
			String venueType,
			String streetAddress,
			String city,
			String stateCode,
			String description,
			PricingUnit pricingUnit,
			BigDecimal price,
			BigDecimal discountPercent,
			int capacity,
			boolean indoor,
			Set<VenueEventType> eventTypes) {
		this.ownerProfile = ownerProfile;
		updateListing(
				name, venueType, streetAddress, city, stateCode, description, pricingUnit,
				price, discountPercent, capacity, indoor, eventTypes);
	}

	public VenueOwnerProfile getOwnerProfile() {
		return ownerProfile;
	}

	public String getName() {
		return name;
	}

	public String getVenueType() {
		return venueType;
	}

	public String getCity() {
		return city;
	}

	public String getStreetAddress() {
		return streetAddress;
	}

	public String getDescription() {
		return description;
	}

	public BigDecimal getDiscountPercent() {
		return discountPercent;
	}

	public String getStateCode() {
		return stateCode;
	}

	public PricingUnit getPricingUnit() {
		return pricingUnit;
	}

	public BigDecimal getPrice() {
		return price;
	}

	public int getCapacity() {
		return capacity;
	}

	public boolean isIndoor() {
		return indoor;
	}

	public boolean isVerified() {
		return verified;
	}

	public VenueStatus getStatus() {
		return status;
	}

	public BigDecimal getEstimatedBookingCost() {
		return estimatedBookingCost;
	}

	public Set<VenueEventType> getEventTypes() {
		return Set.copyOf(eventTypes);
	}

	public User getReviewedBy() {
		return reviewedBy;
	}

	public Instant getReviewedAt() {
		return reviewedAt;
	}

	public String getRejectionReason() {
		return rejectionReason;
	}

	public void approve(User reviewer) {
		requireReviewer(reviewer);
		status = status.approve();
		recordReview(reviewer, null);
	}

	public void reject(User reviewer, String reason) {
		if (reason == null || reason.isBlank() || reason.length() > 1000) {
			throw new IllegalArgumentException("A rejection reason of at most 1000 characters is required");
		}
		requireReviewer(reviewer);
		status = status.reject();
		recordReview(reviewer, reason.trim());
	}

	public void resubmit() {
		status = status.resubmit();
		clearReview();
	}

	public void markMaterialEdit() {
		VenueStatus updatedStatus = status.afterMaterialEdit();
		if (updatedStatus != status) {
			status = updatedStatus;
			clearReview();
		}
	}

	public void markVerified() {
		verified = true;
	}

	public void updateListing(
			String name,
			String venueType,
			String streetAddress,
			String city,
			String stateCode,
			String description,
			PricingUnit pricingUnit,
			BigDecimal price,
			BigDecimal discountPercent,
			int capacity,
			boolean indoor,
			Set<VenueEventType> eventTypes) {
		boolean materialChange = !java.util.Objects.equals(this.name, name)
				|| !java.util.Objects.equals(this.streetAddress, streetAddress)
				|| !java.util.Objects.equals(this.description, description)
                || !java.util.Objects.equals(this.city, city)
                || !java.util.Objects.equals(this.stateCode, stateCode);
		this.name = name;
		this.venueType = venueType;
		this.streetAddress = streetAddress;
		this.city = city;
		this.stateCode = stateCode;
		this.description = description;
		this.pricingUnit = pricingUnit;
		this.price = price;
		this.discountPercent = discountPercent;
		this.capacity = capacity;
		this.indoor = indoor;
		this.eventTypes.clear();
		this.eventTypes.addAll(eventTypes);
		if (materialChange) {
			markMaterialEdit();
		}
	}

	private void recordReview(User reviewer, String reason) {
		reviewedBy = reviewer;
		reviewedAt = Instant.now();
		rejectionReason = reason;
	}

	private void requireReviewer(User reviewer) {
		if (reviewer == null) {
			throw new IllegalArgumentException("A reviewer is required");
		}
	}

	private void clearReview() {
		reviewedBy = null;
		reviewedAt = null;
		rejectionReason = null;
	}
}
