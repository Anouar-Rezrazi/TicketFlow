package com.ticketflow.bookingservice.repos;

import com.ticketflow.bookingservice.entities.EventInventory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Atomic seat inventory.
 * <p>
 * The key idea: "check the stock" and "take the seats" happen in ONE SQL statement
 * ({@link #reserve}). PostgreSQL locks the row while it updates it, so when two customers
 * race for the last seat, the second UPDATE waits, re-reads the row, sees the condition is
 * now false and changes 0 rows. Nobody can read a stale "1 seat left" and act on it.
 */
@Repository
public interface EventInventoryRepo extends JpaRepository<EventInventory, Long> {

    /**
     * Creates the inventory row the first time an event is booked. The seats already held by
     * existing bookings (created before this table existed) are counted in. If two requests
     * create it at the same time, ON CONFLICT makes the second one a no-op.
     */
    @Modifying
    @Query(value = """
            INSERT INTO event_inventory (event_id, capacity, reserved_seats)
            SELECT :eventId, GREATEST(:capacity, held.total), held.total
            FROM (SELECT COALESCE(SUM(seats), 0) AS total FROM bookings
                  WHERE event_id = :eventId AND status IN ('PENDING', 'CONFIRMED')) held
            ON CONFLICT (event_id) DO NOTHING
            """, nativeQuery = true)
    int createIfMissing(@Param("eventId") Long eventId, @Param("capacity") int capacity);

    /**
     * Locks the inventory row of the event until the transaction ends (SELECT ... FOR UPDATE).
     * Bookings of the same event are serialised anyway by {@link #reserve}; taking the lock first
     * also serialises the idempotency check, so two copies of the same request cannot both pass it.
     */
    @Query(value = "SELECT event_id FROM event_inventory WHERE event_id = :eventId FOR UPDATE",
            nativeQuery = true)
    Long lockByEventId(@Param("eventId") Long eventId);

    /**
     * Takes {@code seats} from the stock only if they are available, in one atomic statement.
     * The capacity is refreshed from event-service at the same time.
     *
     * @return 1 if the seats were reserved, 0 if there were not enough left
     */
    @Modifying
    @Query(value = """
            UPDATE event_inventory
            SET capacity = :capacity, reserved_seats = reserved_seats + :seats
            WHERE event_id = :eventId AND reserved_seats + :seats <= :capacity
            """, nativeQuery = true)
    int reserve(@Param("eventId") Long eventId, @Param("capacity") int capacity, @Param("seats") int seats);

    /**
     * Gives {@code seats} back to the stock. The WHERE clause makes it impossible to go below zero.
     *
     * @return 1 if released, 0 if that would have made the reserved count negative (a bug to log)
     */
    @Modifying
    @Query(value = """
            UPDATE event_inventory
            SET reserved_seats = reserved_seats - :seats
            WHERE event_id = :eventId AND reserved_seats >= :seats
            """, nativeQuery = true)
    int release(@Param("eventId") Long eventId, @Param("seats") int seats);
}
