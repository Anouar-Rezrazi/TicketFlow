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
 * The real Feign client, circuit breaker included, against a stub customer-service: it must
 * forward the caller's token (the breaker runs the call on another thread), and "no profile yet"
 * (404) must be an empty answer, not a failure.
 */
@Import(PostgresTestcontainersConfiguration.class)
@SpringBootTest(properties = "eureka.client.enabled=false")
class CustomerClientTest {

    private static final AtomicReference<String> lastPath = new AtomicReference<>();
    private static final AtomicReference<String> lastAuthorization = new AtomicReference<>();
    private static final HttpServer customerService = startStub();

    /** "Bearer alice" has profile 42; any other token has none (404). */
    private static HttpServer startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                lastPath.set(exchange.getRequestURI().getPath());
                String authorization = exchange.getRequestHeaders().getFirst("Authorization");
                lastAuthorization.set(authorization);
                boolean known = "Bearer alice".equals(authorization);
                byte[] body = (known
                        ? "{\"id\":42,\"firstName\":\"Alice\",\"lastName\":\"Doe\",\"email\":\"alice@example.com\"}"
                        : "{\"title\":\"Not Found\",\"status\":404,\"detail\":\"No customer profile\"}")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type",
                        known ? "application/json" : "application/problem+json");
                exchange.sendResponseHeaders(known ? 200 : 404, body.length);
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
    static void customerServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.customer-service[0].uri",
                () -> "http://127.0.0.1:" + customerService.getAddress().getPort());
    }

    @AfterAll
    static void stopStub() {
        customerService.stop(0);
    }

    @Autowired
    CustomerClient client;

    @Test
    void asksForTheProfileOfTheCallersOwnAccount() {
        assertThat(client.me("Bearer alice")).hasValueSatisfying(c -> assertThat(c.id()).isEqualTo(42L));
        assertThat(lastPath.get()).isEqualTo("/api/v1/customers/me");
        assertThat(lastAuthorization.get()).isEqualTo("Bearer alice");
    }

    @Test
    void noProfileYetIsEmptyAndDoesNotOpenTheCircuitBreaker() {
        for (int i = 0; i < 15; i++) {
            assertThat(client.me("Bearer bob")).isEmpty();
        }
        assertThat(client.me("Bearer alice")).isPresent();
    }
}
