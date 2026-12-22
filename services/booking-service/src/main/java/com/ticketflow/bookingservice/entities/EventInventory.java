package com.ticketflow.bookingservice.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Seat stock of one event, owned by booking-service.
 * <p>
 * It is only ever changed through the atomic SQL statements of
 * {@link com.ticketflow.bookingservice.repos.EventInventoryRepo}, never by loading,
 * modifying and saving this entity (that read-then-write would race).
 */
@Entity
@Table(name = "event_inventory")
public class EventInventory {

    @Id
    private Long eventId;

    @Column(nullable = false)
    private int capacity;

    @Column(nullable = false)
    private int reservedSeats;

    protected EventInventory() {
        // required by JPA
    }

    public Long getEventId() { return eventId; }
    public int getCapacity() { return capacity; }
    public int getReservedSeats() { return reservedSeats; }
    public int getAvailableSeats() { return capacity - reservedSeats; }
}
