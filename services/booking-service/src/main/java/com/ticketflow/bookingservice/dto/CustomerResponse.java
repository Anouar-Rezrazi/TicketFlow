package com.ticketflow.bookingservice.dto;

/** Response of customer-service GET /api/v1/customers/me; only the field booking-service needs. */
public record CustomerResponse(Long id) {
}
