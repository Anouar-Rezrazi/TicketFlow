package com.ticketflow.bookingservice.client;

import com.ticketflow.bookingservice.dto.EventResponse;
import org.springframework.stereotype.Component;

/**
 * Fallback for {@link EventClient} when event-service is unreachable or the
 * circuit breaker is open (TP5 — Resilience4J).
 * <p>
 * Returns {@code null} so the booking service can detect the degraded state
 * and answer with an explicit error (503) instead of propagating an exception.
 */
@Component
public class EventClientFallback implements EventClient {

    @Override
    public EventResponse getEvent(Long id) {
        return null;
    }
}
