package com.ticketflow.bookingservice.service;

import com.ticketflow.bookingservice.client.EventClient;
import com.ticketflow.bookingservice.dto.BookingRequest;
import com.ticketflow.bookingservice.dto.EventResponse;
import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.entities.BookingStatus;
import com.ticketflow.bookingservice.exceptions.BookingNotFoundException;
import com.ticketflow.bookingservice.exceptions.EventNotAvailableException;
import com.ticketflow.bookingservice.exceptions.EventServiceUnavailableException;
import com.ticketflow.bookingservice.repos.BookingRepo;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class BookingService {

    /** The id breaks ties, so pages never overlap. */
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final BookingRepo repo;
    private final EventClient eventClient;

    public BookingService(BookingRepo repo, EventClient eventClient) {
        this.repo = repo;
        this.eventClient = eventClient;
    }

    /**
     * Creates a booking after verifying the event exists, is PUBLISHED and has not started yet
     * via OpenFeign (TP4). If event-service is down, the fallback returns null
     * and we throw EventServiceUnavailableException → 503 (TP5).
     */
    public Booking create(BookingRequest request) {
        Optional<EventResponse> found = eventClient.findEvent(request.eventId());

        // TP5: fallback returns null when event-service is unreachable or circuit is open
        if (found == null) {
            throw new EventServiceUnavailableException();
        }

        // TP4: validate the event is in a bookable state. A draft and an unknown id look the
        // same from here (404 on the public endpoint), so neither is revealed to the caller.
        EventResponse event = found.orElseThrow(() -> new EventNotAvailableException(
                "Event " + request.eventId() + " is not available for booking"));
        if (!"PUBLISHED".equals(event.status())) {
            throw new EventNotAvailableException(
                    "Event " + request.eventId() + " is not available for booking (status: " + event.status() + ")");
        }
        // Nothing closes an event when it starts, so the date is checked here too.
        if (event.startsAt() != null && !event.startsAt().isAfter(Instant.now())) {
            throw new EventNotAvailableException("Event " + request.eventId() + " has already started");
        }

        Booking booking = new Booking(request.eventId(), request.customerId(), request.seats());
        booking.confirm();
        return repo.save(booking);
    }

    @Transactional(readOnly = true)
    public Booking get(Long id) {
        return repo.findById(id).orElseThrow(() -> new BookingNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public Page<Booking> listByCustomer(Long customerId, int page, int size) {
        return repo.findByCustomerId(customerId, PageRequest.of(page, size, NEWEST_FIRST));
    }

    @Transactional(readOnly = true)
    public Page<Booking> listByEvent(Long eventId, int page, int size) {
        return repo.findByEventId(eventId, PageRequest.of(page, size, NEWEST_FIRST));
    }

    @Transactional(readOnly = true)
    public long countBookedSeats(Long eventId) {
        return repo.sumSeats(eventId, BookingStatus.CANCELLED);
    }

    /**
     * Looks up the event title via OpenFeign. Returns null if event-service
     * is unreachable (graceful degradation — TP5).
     */
    public String getEventTitle(Long eventId) {
        Optional<EventResponse> found = eventClient.findEvent(eventId);
        return found == null ? null : found.map(EventResponse::title).orElse(null);
    }
}
