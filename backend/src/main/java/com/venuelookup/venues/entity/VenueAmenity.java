package com.venuelookup.venues.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.venuelookup.common.persistence.BaseEntity;

@Entity
@Table(name = "venue_amenities")
public class VenueAmenity extends BaseEntity {

	@NotNull
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "venue_id", nullable = false)
	private Venue venue;

	@NotBlank
	@Size(max = 100)
	@Column(name = "amenity_name", nullable = false, length = 100)
	private String amenityName;

	protected VenueAmenity() {
	}

	public VenueAmenity(Venue venue, String amenityName) {
		this.venue = venue;
		this.amenityName = Amenity.fromLabel(amenityName).label();
	}

	public Venue getVenue() {
		return venue;
	}

	public String getAmenityName() {
		return amenityName;
	}
}
