package com.ticketflow.bookingservice.dto;

/** Seats held by the active (not cancelled) bookings of an event. */
public record BookedSeatsResponse(Long eventId, long seats) {
}
