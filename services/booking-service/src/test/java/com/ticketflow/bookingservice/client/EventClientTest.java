package com.ticketflow.bookingservice.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import com.ticketflow.bookingservice.PostgresTestcontainersConfiguration;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The real Feign client, circuit breaker included, against a stub event-service:
 * it must use the public endpoint without a token, and a 404 must not open the breaker.
 */
@Import(PostgresTestcontainersConfiguration.class)
@SpringBootTest(properties = "eureka.client.enabled=false")
class EventClientTest {

    private static final AtomicReference<String> lastPath = new AtomicReference<>();
    private static final AtomicReference<String> lastAuthorization = new AtomicReference<>();
    private static final HttpServer eventService = startStub();

    private static HttpServer startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                lastPath.set(exchange.getRequestURI().getPath());
                lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                boolean published = exchange.getRequestURI().getPath().equals("/api/v1/events/1");
                byte[] body = (published
                        ? "{\"id\":1,\"title\":\"Concert\",\"venue\":\"Rabat\",\"startsAt\":\"2030-06-20T20:00:00Z\","
                                + "\"price\":10.00,\"capacity\":50,\"status\":\"PUBLISHED\"}"
                        : "{\"title\":\"Not Found\",\"status\":404,\"detail\":\"Event not found\"}")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type",
                        published ? "application/json" : "application/problem+json");
                exchange.sendResponseHeaders(published ? 200 : 404, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void eventServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.event-service[0].uri",
                () -> "http://127.0.0.1:" + eventService.getAddress().getPort());
    }

    @AfterAll
    static void stopStub() {
        eventService.stop(0);
    }

    @Autowired
    EventClient client;

    @Test
    void readsThePublicEndpointWithoutAToken() {
        assertThat(client.findEvent(1L)).hasValueSatisfying(e -> assertThat(e.status()).isEqualTo("PUBLISHED"));
        assertThat(lastPath.get()).isEqualTo("/api/v1/events/1");
        assertThat(lastAuthorization.get()).isNull();
    }

    @Test
    void aDraftOrUnknownEventIsEmptyAndDoesNotOpenTheCircuitBreaker() {
        // More 404s than the breaker's sliding window (10): if they counted as failures,
        // the breaker would open and the last call would get the fallback (null).
        for (int i = 0; i < 15; i++) {
            assertThat(client.findEvent(2L)).isEmpty();
        }
        assertThat(client.findEvent(1L)).isPresent();
    }
}
