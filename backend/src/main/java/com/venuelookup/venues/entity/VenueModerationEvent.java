package com.venuelookup.venues.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.venuelookup.common.persistence.BaseEntity;
import com.venuelookup.users.entity.User;

@Entity
@Table(name = "venue_moderation_events")
public class VenueModerationEvent extends BaseEntity {

	@NotNull
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "venue_id", nullable = false)
	private Venue venue;

	@NotNull
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "actor_user_id", nullable = false)
	private User actor;

	@NotNull
	@Enumerated(EnumType.STRING)
	@Column(name = "from_status", nullable = false, length = 16)
	private VenueStatus fromStatus;

	@NotNull
	@Enumerated(EnumType.STRING)
	@Column(name = "to_status", nullable = false, length = 16)
	private VenueStatus toStatus;

	@Size(max = 1000)
	@Column(name = "rejection_reason", length = 1000)
	private String rejectionReason;

	protected VenueModerationEvent() {
	}

	public VenueModerationEvent(
			Venue venue,
			User actor,
			VenueStatus fromStatus,
			VenueStatus toStatus,
			String rejectionReason) {
		if (venue == null || actor == null || fromStatus == null || toStatus == null) {
			throw new IllegalArgumentException("Venue, actor, and statuses are required");
		}
		if (fromStatus == toStatus) {
			throw new IllegalArgumentException("A moderation event must change venue status");
		}
		if (toStatus == VenueStatus.REJECTED && (rejectionReason == null || rejectionReason.isBlank())) {
			throw new IllegalArgumentException("A rejection reason is required");
		}
		this.venue = venue;
		this.actor = actor;
		this.fromStatus = fromStatus;
		this.toStatus = toStatus;
		this.rejectionReason = rejectionReason == null ? null : rejectionReason.trim();
	}

	public Venue getVenue() {
		return venue;
	}

	public User getActor() {
		return actor;
	}

	public VenueStatus getFromStatus() {
		return fromStatus;
	}

	public VenueStatus getToStatus() {
		return toStatus;
	}

	public String getRejectionReason() {
		return rejectionReason;
	}
}
