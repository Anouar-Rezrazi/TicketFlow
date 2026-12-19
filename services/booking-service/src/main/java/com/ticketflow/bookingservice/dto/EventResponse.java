package com.ticketflow.bookingservice.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Response returned by event-service GET /api/v1/events/{id}.
 * Only the fields needed by booking-service are declared.
 */
public record EventResponse(
        Long id,
        String title,
        String venue,
        Instant startsAt,
        BigDecimal price,
        int capacity,
        String status) {
}
