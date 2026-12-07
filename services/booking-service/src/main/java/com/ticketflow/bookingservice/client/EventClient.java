package com.ticketflow.bookingservice.client;

import com.ticketflow.bookingservice.dto.EventResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Declarative REST client for event-service (TP4 — OpenFeign).
 * <p>
 * {@code name = "event-service"} matches the application name registered in Eureka,
 * so the URL is resolved via service discovery ({@code lb://event-service}).
 * <p>
 * The fallback class provides a degraded response when the circuit breaker is open
 * or event-service is unreachable (TP5 — Resilience4J).
 */
@FeignClient(name = "event-service", fallback = EventClientFallback.class)
public interface EventClient {

    @GetMapping("/api/events/{id}")
    EventResponse getEvent(@PathVariable("id") Long id);
}
