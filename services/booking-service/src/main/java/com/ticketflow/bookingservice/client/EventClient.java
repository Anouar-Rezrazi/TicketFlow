package com.ticketflow.bookingservice.client;

import com.ticketflow.bookingservice.dto.EventResponse;
import java.util.Optional;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Declarative REST client for event-service (TP4 — OpenFeign).
 * <p>
 * {@code name = "event-service"} matches the application name registered in Eureka,
 * so the URL is resolved via service discovery ({@code lb://event-service}).
 * <p>
 * It reads the <b>public</b> event endpoint: booking-service only ever books PUBLISHED events,
 * so it needs neither drafts nor a privileged token (least privilege). A draft or an unknown id
 * answers 404; {@code dismiss404} turns that into {@code Optional.empty()} instead of an error,
 * so it is not counted as a failure by the circuit breaker.
 * <p>
 * The fallback class provides a degraded response when the circuit breaker is open
 * or event-service is unreachable (TP5 — Resilience4J).
 */
@FeignClient(name = "event-service", fallback = EventClientFallback.class, dismiss404 = true)
public interface EventClient {

    /**
     * @return the event if it is public (PUBLISHED or CLOSED), {@code Optional.empty()} if it is
     *         a draft or does not exist, or {@code null} if event-service could not be reached
     */
    @GetMapping("/api/v1/events/{id}")
    Optional<EventResponse> findEvent(@PathVariable("id") Long id);
}
