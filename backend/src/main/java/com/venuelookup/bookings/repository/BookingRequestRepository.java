package com.venuelookup.bookings.repository;

import java.util.UUID;
import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;

import com.venuelookup.bookings.entity.BookingRequest;
import com.venuelookup.bookings.entity.BookingStatus;

public interface BookingRequestRepository extends JpaRepository<BookingRequest, UUID> {

	boolean existsByReference(String reference);

	boolean existsByCustomer_IdAndVenue_IdAndBookingDateAndStartTimeAndEndTimeAndStatus(
			UUID customerId,
			UUID venueId,
			LocalDate bookingDate,
			LocalTime startTime,
			LocalTime endTime,
			BookingStatus status);

	long countByCustomer_IdAndStatus(UUID customerId, BookingStatus status);

	@Query("""
			select (count(booking) > 0)
			from BookingRequest booking
			where booking.venue.id = :venueId
			  and booking.bookingDate = :bookingDate
			  and booking.status = :status
			  and booking.startTime < :requestedEnd
			  and booking.endTime > :requestedStart
			""")
	boolean existsOverlappingBooking(
			@Param("venueId") UUID venueId,
			@Param("bookingDate") LocalDate bookingDate,
			@Param("status") BookingStatus status,
			@Param("requestedStart") LocalTime requestedStart,
			@Param("requestedEnd") LocalTime requestedEnd);

	Page<BookingRequest> findAllByCustomer_Id(UUID customerId, Pageable pageable);
}
