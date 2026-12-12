package com.venuelookup.venues.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import com.venuelookup.common.persistence.BaseEntity;

@Entity
@Table(name = "venue_images")
public class VenueImage extends BaseEntity {

	@NotNull
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "venue_id", nullable = false)
	private Venue venue;

	@NotBlank
	@Size(max = 2048)
	@Column(name = "image_url", nullable = false, length = 2048)
	private String imageUrl;

	@NotBlank
	@Size(max = 255)
	@Column(name = "alt_text", nullable = false, length = 255)
	private String altText;

	@PositiveOrZero
	@Column(name = "display_order", nullable = false)
	private int displayOrder;

	@Size(max = 512)
	@Column(name = "storage_key", length = 512)
	private String storageKey;

	protected VenueImage() {
	}

	public VenueImage(Venue venue, String imageUrl, String altText, int displayOrder) {
		this(venue, imageUrl, altText, displayOrder, null);
	}

	public VenueImage(Venue venue, String imageUrl, String altText, int displayOrder, String storageKey) {
		this.venue = venue;
		this.imageUrl = imageUrl;
		this.altText = altText;
		this.displayOrder = displayOrder;
		this.storageKey = storageKey;
	}

	public Venue getVenue() {
		return venue;
	}

	public String getImageUrl() {
		return imageUrl;
	}

	public String getAltText() {
		return altText;
	}

	public int getDisplayOrder() {
		return displayOrder;
	}

	public String getStorageKey() {
		return storageKey;
	}

	public void setDisplayOrder(int displayOrder) {
		this.displayOrder = displayOrder;
	}
}
