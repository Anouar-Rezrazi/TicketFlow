package com.ticketflow.apigateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Starts the gateway on a random port and a tiny stub HTTP server standing in for
 * customer-service, so the routing can be tested without running the real service.
 *
 * <p>Eureka is disabled: lb://customer-service is resolved by the in-memory
 * SimpleDiscoveryClient (declared below) instead of the real Eureka server.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "eureka.client.enabled=false")
class GatewayRoutingTest {

    private static final AtomicReference<String> lastBackendPath = new AtomicReference<>();
    private static final HttpServer backend = startBackend();
    private static final JwtTestSupport jwt = JwtTestSupport.start();

    private static HttpServer startBackend() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                lastBackendPath.set(exchange.getRequestURI().getPath());
                byte[] body = "{\"id\":1,\"firstName\":\"Sara\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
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
    static void backendUrl(DynamicPropertyRegistry registry) {
        // Declares the stub as the one and only instance of "customer-service"
        registry.add("spring.cloud.discovery.client.simple.instances.customer-service[0].uri",
                () -> "http://127.0.0.1:" + backend.getAddress().getPort());
        registry.add("spring.cloud.discovery.client.simple.instances.event-service[0].uri",
                () -> "http://127.0.0.1:" + backend.getAddress().getPort());
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", jwt::jwkSetUri);
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> JwtTestSupport.ISSUER);
        registry.add("ticketflow.security.jwt.audience", () -> JwtTestSupport.AUDIENCE);
    }

    @AfterAll
    static void stopBackend() {
        backend.stop(0);
        jwt.stop();
    }

    @Value("${local.server.port}")
    int port;

    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> get(String path) throws Exception {
        return get(path, null);
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .GET()
                .header("Authorization", token == null ? "" : "Bearer " + token)
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void forwardsExplicitCustomerRouteToTheBackend() throws Exception {
        HttpResponse<String> response = get("/api/v1/customers/1", jwt.validToken());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("Sara");
        assertThat(response.headers().firstValue("X-Served-By")).contains("api-gateway");
        assertThat(lastBackendPath.get()).isEqualTo("/api/v1/customers/1");
    }

    @Test
    void doesNotExposeDiscoveredServicesByName() throws Exception {
        assertThat(get("/customer-service/api/v1/customers/1").statusCode()).isEqualTo(401);
        assertThat(get("/customer-service/actuator/health").statusCode()).isEqualTo(401);
    }

    @Test
    void addsTheGatewayResponseHeader() throws Exception {
        HttpResponse<String> response = get("/api/v1/customers", jwt.validToken());

        assertThat(response.headers().firstValue("X-Served-By")).contains("api-gateway");
    }

    @Test
    void unknownPathsAreNotRouted() throws Exception {
        assertThat(get("/api/v1/unknown").statusCode()).isEqualTo(401);
    }

    @Test
    void unlistedEndpointIsDenied() throws Exception {
        assertThat(get("/unlisted", jwt.validToken()).statusCode()).isEqualTo(403);
    }

    @Test
    void healthEndpointIsUp() throws Exception {
        HttpResponse<String> response = get("/actuator/health");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("UP");
    }

    @Test
    void publicEventBrowsingDoesNotRequireAuthentication() throws Exception {
        HttpResponse<String> response = get("/api/v1/events");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(lastBackendPath.get()).isEqualTo("/api/v1/events");
    }

    @Test
    void customerRegistrationDoesNotRequireAuthentication() throws Exception {
        HttpResponse<String> response = post("/api/v1/customers");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(lastBackendPath.get()).isEqualTo("/api/v1/customers");
    }

    @Test
    void protectedEndpointRejectsMissingAuthentication() throws Exception {
        assertThat(get("/api/v1/customers/1").statusCode()).isEqualTo(401);
    }

    @Test
    void protectedEndpointRejectsMalformedJwt() throws Exception {
        assertThat(get("/api/v1/customers/1", "not-a-jwt").statusCode()).isEqualTo(401);
    }

    @Test
    void protectedEndpointRejectsExpiredJwt() throws Exception {
        assertThat(get("/api/v1/customers/1", jwt.expiredToken()).statusCode()).isEqualTo(401);
    }

    @Test
    void protectedEndpointRejectsWrongAudience() throws Exception {
        assertThat(get("/api/v1/customers/1", jwt.wrongAudienceToken()).statusCode()).isEqualTo(401);
    }

    @Test
    void unversionedPathsAreNotRouted() throws Exception {
        assertThat(get("/api/customers/1").statusCode()).isEqualTo(401);
    }
}
