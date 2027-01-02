package com.venuelookup.bookings.repository;

import java.util.UUID;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;

import com.venuelookup.bookings.entity.BookingRequest;
import com.venuelookup.bookings.entity.BookingStatus;

public interface BookingRequestRepository extends JpaRepository<BookingRequest, UUID> {

	boolean existsByReference(String reference);

	// Scalar lookup avoids attaching a stale booking entity before the
	// per-venue decision lock is acquired.
	@Query("select booking.venue.id from BookingRequest booking where booking.id = :bookingId")
	Optional<UUID> findVenueIdForDecision(@Param("bookingId") UUID bookingId);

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

	@EntityGraph(attributePaths = "customer")
	Page<BookingRequest> findAllByCustomer_Id(UUID customerId, Pageable pageable);

	@EntityGraph(attributePaths = "customer")
	Page<BookingRequest> findAllByCustomer_IdAndStatus(
			UUID customerId, BookingStatus status, Pageable pageable);

	@EntityGraph(attributePaths = "customer")
	@Query("""
			select booking from BookingRequest booking
			where booking.venue.ownerProfile.user.id = :ownerId
			  and (:status is null or booking.status = :status)
			  and (:venueId is null or booking.venue.id = :venueId)
			""")
	Page<BookingRequest> findOwnerBookings(
			@Param("ownerId") UUID ownerId,
			@Param("status") BookingStatus status,
			@Param("venueId") UUID venueId,
			Pageable pageable);

	@EntityGraph(attributePaths = "customer")
	@Query("""
			select booking from BookingRequest booking
			where (:status is null or booking.status = :status)
			""")
	Page<BookingRequest> findAdminBookings(
			@Param("status") BookingStatus status,
			Pageable pageable);

	List<BookingRequest> findAllByVenue_IdAndStatusAndBookingDateBetweenOrderByBookingDateAscStartTimeAsc(
			UUID venueId, BookingStatus status, LocalDate from, LocalDate to);

	@Query("""
			select pending.id from BookingRequest pending
			where pending.id in :bookingIds
			  and pending.status = :pendingStatus
			  and exists (
			      select accepted.id from BookingRequest accepted
			      where accepted.venue.id = pending.venue.id
			        and accepted.bookingDate = pending.bookingDate
			        and accepted.status = :acceptedStatus
			        and accepted.startTime < pending.endTime
			        and accepted.endTime > pending.startTime
			  )
			""")
	List<UUID> findIdsWithAcceptedOverlap(
			@Param("bookingIds") Collection<UUID> bookingIds,
			@Param("pendingStatus") BookingStatus pendingStatus,
			@Param("acceptedStatus") BookingStatus acceptedStatus);
}
