package com.ticketflow.bookingservice.client;

import com.ticketflow.bookingservice.dto.EventResponse;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Fallback for {@link EventClient} when event-service is unreachable or the
 * circuit breaker is open (TP5 — Resilience4J).
 * <p>
 * Returns {@code null}, not {@code Optional.empty()}: "we could not ask" must stay distinct
 * from "the event does not exist", so the booking service can answer 503 rather than 409.
 */
@Component
public class EventClientFallback implements EventClient {

    @Override
    @SuppressWarnings("OptionalAssignedToNull")
    public Optional<EventResponse> findEvent(Long id) {
        return null;
    }
}
