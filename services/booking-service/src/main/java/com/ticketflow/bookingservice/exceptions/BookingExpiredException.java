package com.ticketflow.bookingservice.exceptions;

/** The temporary hold ran out before the booking was confirmed; its seats were released. */
public class BookingExpiredException extends RuntimeException {
    public BookingExpiredException(Long id) {
        super("Booking " + id + " has expired; its seats were released. Please book again.");
    }
}
