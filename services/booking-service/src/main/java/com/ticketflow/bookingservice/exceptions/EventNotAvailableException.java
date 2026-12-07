package com.ticketflow.bookingservice.exceptions;

public class EventNotAvailableException extends RuntimeException {
    public EventNotAvailableException(String message) {
        super(message);
    }
}
