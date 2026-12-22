package com.ticketflow.bookingservice.exceptions;

/** The signed-in account has no customer profile yet, so it cannot book. */
public class NoCustomerProfileException extends RuntimeException {
    public NoCustomerProfileException() {
        super("Create your customer profile before booking");
    }
}
