package com.ticketflow.bookingservice.exceptions;

public class EventServiceUnavailableException extends RuntimeException {
    public EventServiceUnavailableException() {
        super("event-service is currently unavailable; please try again later");
    }
}
