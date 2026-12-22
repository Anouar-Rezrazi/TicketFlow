package com.ticketflow.bookingservice.exceptions;

/** The same Idempotency-Key was sent again with a different request body. */
public class IdempotencyKeyReusedException extends RuntimeException {
    public IdempotencyKeyReusedException(String key) {
        super("Idempotency-Key '" + key + "' was already used for a different booking request");
    }
}
