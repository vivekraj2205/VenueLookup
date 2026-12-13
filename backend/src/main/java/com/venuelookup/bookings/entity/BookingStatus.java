package com.venuelookup.bookings.entity;

import com.venuelookup.users.entity.UserRole;

public enum BookingStatus {
	PENDING,
	ACCEPTED,
	REJECTED,
	CANCELLED,
	COMPLETED;

	public BookingStatus transitionTo(BookingStatus next, UserRole role) {
		if (!canTransitionTo(next, role)) {
			throw new IllegalStateException("The requested booking status transition is not allowed");
		}
		return next;
	}

	public boolean canTransitionTo(BookingStatus next, UserRole role) {
		if (next == null || role == null) {
			return false;
		}
		if (this == PENDING) {
			return switch (next) {
				case ACCEPTED, REJECTED -> role == UserRole.OWNER || role == UserRole.ADMIN;
				case CANCELLED -> role == UserRole.CUSTOMER || role == UserRole.ADMIN;
				default -> false;
			};
		}
		return this == ACCEPTED && role == UserRole.ADMIN
				&& (next == CANCELLED || next == COMPLETED);
	}
}
