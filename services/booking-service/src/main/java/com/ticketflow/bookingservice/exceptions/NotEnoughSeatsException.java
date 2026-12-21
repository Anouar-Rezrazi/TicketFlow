package com.ticketflow.bookingservice.exceptions;

/** The atomic reservation found fewer free seats than requested. */
public class NotEnoughSeatsException extends RuntimeException {
    public NotEnoughSeatsException(Long eventId, int requested) {
        super("Not enough seats left for event " + eventId + " (requested: " + requested + ")");
    }
}
