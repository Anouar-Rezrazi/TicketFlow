package com.ticketflow.bookingservice.repos;

import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.entities.BookingStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface BookingRepo extends JpaRepository<Booking, Long> {

    Page<Booking> findByCustomerId(Long customerId, Pageable pageable);

    Page<Booking> findByEventId(Long eventId, Pageable pageable);

    @Query("""
            select coalesce(sum(b.seats), 0) from Booking b
            where b.eventId = :eventId and b.status <> :excluded
            """)
    long sumSeats(@Param("eventId") Long eventId, @Param("excluded") BookingStatus excluded);
}
