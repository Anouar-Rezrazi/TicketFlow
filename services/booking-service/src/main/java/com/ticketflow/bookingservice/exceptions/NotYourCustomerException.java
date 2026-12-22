package com.ticketflow.bookingservice.exceptions;

/** The request names a customer that is not the signed-in account's own profile. */
public class NotYourCustomerException extends RuntimeException {
    public NotYourCustomerException(Long customerId) {
        super("You can only book for your own customer profile, not for customer " + customerId);
    }
}
