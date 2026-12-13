package com.venuelookup.bookings.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.venuelookup.bookings.entity.BookingEvent;

public interface BookingEventRepository extends JpaRepository<BookingEvent, UUID> {

	List<BookingEvent> findAllByBookingRequest_IdOrderByCreatedAtAsc(UUID bookingId);
}
