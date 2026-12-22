package com.ticketflow.bookingservice.dto;

import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.entities.BookingStatus;
import java.time.Instant;

public record BookingResponse(
        Long id,
        Long eventId,
        Long customerId,
        int seats,
        BookingStatus status,
        String eventTitle,
        Instant createdAt,
        /** End of the temporary hold while PENDING; null otherwise. */
        Instant expiresAt) {

    public static BookingResponse from(Booking b, String eventTitle) {
        return new BookingResponse(b.getId(), b.getEventId(), b.getCustomerId(),
                b.getSeats(), b.getStatus(), eventTitle, b.getCreatedAt(), b.getExpiresAt());
    }

    public static BookingResponse from(Booking b) {
        return from(b, null);
    }
}
