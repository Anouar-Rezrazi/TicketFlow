package com.ticketflow.bookingservice.entities;

/**
 * Lifecycle of a booking.
 * <pre>
 *   PENDING ──confirm──▶ CONFIRMED ──cancel──▶ CANCELLED
 *      │  └──cancel──────────────────────────▶ CANCELLED
 *      └──hold expired──▶ EXPIRED
 * </pre>
 * PENDING and CONFIRMED hold seats; CANCELLED and EXPIRED have released them.
 */
public enum BookingStatus {
    /** Seats are held temporarily, waiting for payment, until {@code expiresAt}. */
    PENDING,
    CONFIRMED,
    CANCELLED,
    /** The hold ran out before confirmation; its seats went back to the stock. */
    EXPIRED;

    /** True when a booking in this state still holds seats in the inventory. */
    public boolean holdsSeats() {
        return this == PENDING || this == CONFIRMED;
    }
}
