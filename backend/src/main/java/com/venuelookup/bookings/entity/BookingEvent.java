package com.venuelookup.bookings.entity;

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
@Table(name = "booking_events")
public class BookingEvent extends BaseEntity {

	@NotNull
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "booking_request_id", nullable = false)
	private BookingRequest bookingRequest;

	@NotNull
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "actor_user_id", nullable = false)
	private User actor;

	@NotNull
	@Enumerated(EnumType.STRING)
	@Column(name = "from_status", nullable = false, length = 16)
	private BookingStatus fromStatus;

	@NotNull
	@Enumerated(EnumType.STRING)
	@Column(name = "to_status", nullable = false, length = 16)
	private BookingStatus toStatus;

	@Size(max = 500)
	@Column(length = 500)
	private String reason;

	protected BookingEvent() {
	}

	public BookingEvent(
			BookingRequest bookingRequest,
			User actor,
			BookingStatus fromStatus,
			BookingStatus toStatus,
			String reason) {
		if (bookingRequest == null || actor == null || fromStatus == null || toStatus == null
				|| fromStatus == toStatus) {
			throw new IllegalArgumentException("Booking, actor, and a real status transition are required");
		}
		this.bookingRequest = bookingRequest;
		this.actor = actor;
		this.fromStatus = fromStatus;
		this.toStatus = toStatus;
		this.reason = reason == null || reason.isBlank() ? null : reason.trim();
	}

	public BookingRequest getBookingRequest() {
		return bookingRequest;
	}

	public User getActor() {
		return actor;
	}

	public BookingStatus getFromStatus() {
		return fromStatus;
	}

	public BookingStatus getToStatus() {
		return toStatus;
	}

	public String getReason() {
		return reason;
	}
}
