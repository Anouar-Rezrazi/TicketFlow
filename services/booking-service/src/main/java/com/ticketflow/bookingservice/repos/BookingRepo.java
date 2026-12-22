package com.ticketflow.bookingservice.repos;

import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.entities.BookingStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface BookingRepo extends JpaRepository<Booking, Long> {

    Page<Booking> findByCustomerId(Long customerId, Pageable pageable);

    Page<Booking> findByEventId(Long eventId, Pageable pageable);

    Page<Booking> findByOwnerId(String ownerId, Pageable pageable);

    /** The booking already created by this customer with this Idempotency-Key, if any. */
    Optional<Booking> findByCustomerIdAndIdempotencyKey(Long customerId, String idempotencyKey);

    /**
     * Loads a booking and locks its row (SELECT ... FOR UPDATE), so a confirm, a cancel and the
     * expiry job can never change the same booking at the same time (no double release of seats).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") Long id);

    /**
     * Pending holds whose deadline has passed, locked for the caller. SKIP LOCKED lets several
     * instances of booking-service run the expiry job at once without blocking each other or
     * expiring the same booking twice.
     */
    @Query(value = """
            SELECT * FROM bookings
            WHERE status = 'PENDING' AND expires_at <= :now
            ORDER BY expires_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<Booking> lockExpiredHolds(@Param("now") Instant now, @Param("limit") int limit);

    @Query("""
            select coalesce(sum(b.seats), 0) from Booking b
            where b.eventId = :eventId and b.status in :statuses
            """)
    long sumSeats(@Param("eventId") Long eventId, @Param("statuses") Collection<BookingStatus> statuses);
}
