package com.venuelookup.bookings.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import com.venuelookup.common.persistence.BaseEntity;
import com.venuelookup.users.entity.User;
import com.venuelookup.venues.entity.Venue;

@Entity
@Table(name = "booking_requests")
public class BookingRequest extends BaseEntity {

	@NotNull
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "venue_id", nullable = false)
	private Venue venue;

	@NotNull
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "customer_user_id", nullable = false)
	private User customer;

	@NotBlank
	@Size(max = 80)
	@Column(name = "event_type", nullable = false, length = 80)
	private String eventType;

	@NotNull
	@Column(name = "booking_date", nullable = false)
	private LocalDate bookingDate;

	@NotNull
	@Column(name = "start_time", nullable = false)
	private LocalTime startTime;

	@NotNull
	@Column(name = "end_time", nullable = false)
	private LocalTime endTime;

	@Positive
	@Column(name = "guest_count", nullable = false)
	private int guestCount;

	@NotNull
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private BookingStatus status = BookingStatus.PENDING;

	@NotNull
	@DecimalMin("0.01")
	@Column(name = "estimated_total", nullable = false, precision = 12, scale = 2)
	private BigDecimal estimatedTotal;

	@NotNull
	@DecimalMin("0.00")
	@Column(name = "estimated_deposit", nullable = false, precision = 12, scale = 2)
	private BigDecimal estimatedDeposit = BigDecimal.ZERO;

	@NotNull
	@Size(max = 2000)
	@Column(name = "request_message", nullable = false, length = 2000)
	private String requestMessage = "";

	protected BookingRequest() {
	}

	public Venue getVenue() {
		return venue;
	}

	public User getCustomer() {
		return customer;
	}

	public String getEventType() {
		return eventType;
	}

	public LocalDate getBookingDate() {
		return bookingDate;
	}

	public LocalTime getStartTime() {
		return startTime;
	}

	public LocalTime getEndTime() {
		return endTime;
	}

	public int getGuestCount() {
		return guestCount;
	}

	public BookingStatus getStatus() {
		return status;
	}

	public BigDecimal getEstimatedTotal() {
		return estimatedTotal;
	}

	public BigDecimal getEstimatedDeposit() {
		return estimatedDeposit;
	}
}
