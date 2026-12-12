package com.venuelookup.venues.entity;

public enum VenueStatus {
	PENDING,
	APPROVED,
	REJECTED;

	public VenueStatus approve() {
		requirePending("approved");
		return APPROVED;
	}

	public VenueStatus reject() {
		requirePending("rejected");
		return REJECTED;
	}

	public VenueStatus resubmit() {
		if (this != REJECTED) {
			throw new IllegalStateException("Only a rejected venue can be resubmitted");
		}
		return PENDING;
	}

	public VenueStatus afterMaterialEdit() {
		return this == APPROVED ? PENDING : this;
	}

	private void requirePending(String targetStatus) {
		if (this != PENDING) {
			throw new IllegalStateException("Only a pending venue can be " + targetStatus);
		}
	}
}
