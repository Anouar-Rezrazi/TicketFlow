package com.ticketflow.customerservice.exceptions;

/** The signed-in account has no customer profile yet. */
public class NoProfileException extends RuntimeException {

    public NoProfileException() {
        super("No customer profile is linked to this account yet");
    }
}
