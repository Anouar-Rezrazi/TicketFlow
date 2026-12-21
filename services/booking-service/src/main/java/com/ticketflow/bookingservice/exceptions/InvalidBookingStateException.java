package com.ticketflow.bookingservice.exceptions;

import com.ticketflow.bookingservice.entities.BookingStatus;

/** A transition that the booking's current state does not allow (e.g. confirming an EXPIRED booking). */
public class InvalidBookingStateException extends RuntimeException {
    public InvalidBookingStateException(Long id, BookingStatus status, String action) {
        super("Cannot " + action + " booking " + id + " in status " + status);
    }
}
