package com.ticketflow.bookingservice.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record BookingRequest(
        @NotNull Long eventId,
        @NotNull Long customerId,
        @Positive int seats) {
}
