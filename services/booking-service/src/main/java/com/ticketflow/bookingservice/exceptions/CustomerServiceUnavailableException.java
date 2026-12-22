package com.ticketflow.bookingservice.exceptions;

public class CustomerServiceUnavailableException extends RuntimeException {
    public CustomerServiceUnavailableException() {
        super("customer-service is currently unavailable; please try again later");
    }
}
