package com.venuelookup.bookings.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.venuelookup.bookings.entity.BookingRequest;

public interface BookingRequestRepository extends JpaRepository<BookingRequest, UUID> {
}
