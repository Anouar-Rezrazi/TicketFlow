package com.ticketflow.bookingservice.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * @param customerId optional since step-10: the booking is always made for the profile of the
 *                   signed-in account. If it is sent anyway, it must be that profile's id (else 403).
 */
public record BookingRequest(
        @NotNull Long eventId,
        Long customerId,
        @Positive int seats) {

    public BookingRequest withCustomerId(Long id) {
        return new BookingRequest(eventId, id, seats);
    }
}
