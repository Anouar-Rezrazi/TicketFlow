package com.ticketflow.customerservice.exceptions;

/** An account owns at most one customer profile. */
public class ProfileAlreadyExistsException extends RuntimeException {

    public ProfileAlreadyExistsException(Long id) {
        super("This account already has a customer profile (" + id + "); update it instead");
    }
}
