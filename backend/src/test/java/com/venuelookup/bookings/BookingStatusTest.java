package com.venuelookup.bookings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.EnumSet;

import org.junit.jupiter.api.Test;

import com.venuelookup.bookings.entity.BookingStatus;
import com.venuelookup.users.entity.UserRole;

class BookingStatusTest {

	@Test
	void acceptsEveryAllowedTransitionAndRejectsEveryOtherCombination() {
		for (BookingStatus current : BookingStatus.values()) {
			for (BookingStatus next : BookingStatus.values()) {
				for (UserRole role : UserRole.values()) {
					boolean allowed = allowed(current, next, role);
					if (allowed) {
						assertEquals(next, current.transitionTo(next, role),
								() -> current + " -> " + next + " as " + role);
					}
					else {
						assertThrows(IllegalStateException.class, () -> current.transitionTo(next, role),
								() -> current + " -> " + next + " as " + role);
					}
				}
			}
		}
	}

	private boolean allowed(BookingStatus current, BookingStatus next, UserRole role) {
		if (current == BookingStatus.PENDING) {
			return switch (next) {
				case ACCEPTED, REJECTED -> EnumSet.of(UserRole.OWNER, UserRole.ADMIN).contains(role);
				case CANCELLED -> EnumSet.of(UserRole.CUSTOMER, UserRole.ADMIN).contains(role);
				default -> false;
			};
		}
		return current == BookingStatus.ACCEPTED
				&& role == UserRole.ADMIN
				&& (next == BookingStatus.CANCELLED || next == BookingStatus.COMPLETED);
	}
}
