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
        registry.add("spring.cloud.discovery.client.simple.instances.booking-service[0].uri",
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

    private HttpResponse<String> post(String path, String token) throws Exception {
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + path))
                .POST(HttpRequest.BodyPublishers.noBody());
        if (token != null) {
            requestBuilder.header("Authorization", "Bearer " + token);
        }
        HttpRequest request = requestBuilder.build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> delete(String path, String token) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .DELETE()
                .header("Authorization", "Bearer " + token)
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
        HttpResponse<String> response = get("/api/v1/customers", jwt.validToken("ADMIN"));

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

        response = get("/api/v1/events/");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(lastBackendPath.get()).isEqualTo("/api/v1/events/");

        response = get("/api/v1/events/venues");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(lastBackendPath.get()).isEqualTo("/api/v1/events/venues");

        response = get("/api/v1/events/1");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(lastBackendPath.get()).isEqualTo("/api/v1/events/1");
    }

    @Test
    void creatingACustomerProfileRequiresSigningIn() throws Exception {
        assertThat(post("/api/v1/customers", null).statusCode()).isEqualTo(401);

        HttpResponse<String> response = post("/api/v1/customers", jwt.validToken("CUSTOMER"));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(lastBackendPath.get()).isEqualTo("/api/v1/customers");
    }

    @Test
    void customerReachesTheirOwnProfileAndBookings() throws Exception {
        assertThat(get("/api/v1/customers/me", jwt.validToken("CUSTOMER")).statusCode()).isEqualTo(200);
        assertThat(lastBackendPath.get()).isEqualTo("/api/v1/customers/me");
        assertThat(get("/api/v1/bookings/me", jwt.validToken("CUSTOMER")).statusCode()).isEqualTo(200);
        assertThat(lastBackendPath.get()).isEqualTo("/api/v1/bookings/me");
        assertThat(get("/api/v1/customers/me", jwt.validToken("ORGANIZER")).statusCode()).isEqualTo(403);
    }

    @Test
    void onlyAnAdministratorListsBookingsByCustomerOrEvent() throws Exception {
        assertThat(get("/api/v1/bookings?customerId=1", jwt.validToken("CUSTOMER")).statusCode()).isEqualTo(403);
        assertThat(get("/api/v1/bookings?customerId=1", jwt.validToken("ADMIN")).statusCode()).isEqualTo(200);
    }

    @Test
    void publicBookedSeatsDoesNotRequireAuthentication() throws Exception {
        HttpResponse<String> response = get("/api/v1/bookings/booked-seats?eventId=1");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(lastBackendPath.get()).isEqualTo("/api/v1/bookings/booked-seats");
    }

    @Test
    void customerRouteRejectsWrongRole() throws Exception {
        assertThat(get("/api/v1/customers/1", jwt.validToken("ORGANIZER")).statusCode())
                .isEqualTo(403);
    }

    @Test
    void customerRouteRejectsJwtWithoutRealmRoles() throws Exception {
        assertThat(get("/api/v1/customers/1", jwt.noRolesToken()).statusCode())
                .isEqualTo(403);
    }

    @Test
    void diagnosticCustomerRoutesAcceptJwtWithoutRealmRoles() throws Exception {
        assertThat(get("/api/v1/customers/whoami", jwt.noRolesToken()).statusCode())
                .isEqualTo(200);
        assertThat(get("/api/v1/customers/config-demo", jwt.noRolesToken()).statusCode())
                .isEqualTo(200);
    }

    @Test
    void customerCanAccessCustomerProfile() throws Exception {
        assertThat(get("/api/v1/customers/1", jwt.validToken("CUSTOMER")).statusCode())
                .isEqualTo(200);
    }

    @Test
    void customerCannotListCustomers() throws Exception {
        assertThat(get("/api/v1/customers", jwt.validToken("CUSTOMER")).statusCode())
                .isEqualTo(403);
    }

    @Test
    void adminCanListCustomers() throws Exception {
        assertThat(get("/api/v1/customers", jwt.validToken("ADMIN")).statusCode())
                .isEqualTo(200);
    }

    @Test
    void customerCannotDeleteCustomer() throws Exception {
        assertThat(delete("/api/v1/customers/1", jwt.validToken("CUSTOMER")).statusCode())
                .isEqualTo(403);
    }

    @Test
    void adminCanDeleteCustomer() throws Exception {
        assertThat(delete("/api/v1/customers/1", jwt.validToken("ADMIN")).statusCode())
                .isEqualTo(200);
    }

    @Test
    void adminCanAccessCustomerRoute() throws Exception {
        assertThat(get("/api/v1/customers/1", jwt.validToken("ADMIN")).statusCode())
                .isEqualTo(200);
    }

    @Test
    void organizerCanManageEvents() throws Exception {
        assertThat(post("/api/v1/events", jwt.validToken("ORGANIZER")).statusCode())
                .isEqualTo(200);
    }

    @Test
    void eventManagementRejectsCustomerRole() throws Exception {
        assertThat(post("/api/v1/events", jwt.validToken("CUSTOMER")).statusCode())
                .isEqualTo(403);
    }

    @Test
    void adminCanManageEventsWithAdminRole() throws Exception {
        assertThat(post("/api/v1/events", jwt.validToken("ADMIN")).statusCode())
                .isEqualTo(200);
    }

    @Test
    void customerCanAccessBookingRoute() throws Exception {
        assertThat(get("/api/v1/bookings/1", jwt.validToken("CUSTOMER")).statusCode())
                .isEqualTo(200);
    }

    @Test
    void customerCannotListBookingsByCustomerOrEvent() throws Exception {
        // step-10: a customer lists their own bookings with GET /api/v1/bookings/me instead.
        assertThat(get("/api/v1/bookings", jwt.validToken("CUSTOMER")).statusCode())
                .isEqualTo(403);
    }

    @Test
    void organizerCannotListBookings() throws Exception {
        assertThat(get("/api/v1/bookings", jwt.validToken("ORGANIZER")).statusCode())
                .isEqualTo(403);
    }

    @Test
    void bookingListRejectsJwtWithoutRealmRoles() throws Exception {
        assertThat(get("/api/v1/bookings", jwt.noRolesToken()).statusCode())
                .isEqualTo(403);
    }

    @Test
    void bookingRouteRejectsOrganizerRole() throws Exception {
        assertThat(get("/api/v1/bookings/1", jwt.validToken("ORGANIZER")).statusCode())
                .isEqualTo(403);
    }

    @Test
    void adminCanAccessBookingDetail() throws Exception {
        assertThat(get("/api/v1/bookings/1", jwt.validToken("ADMIN")).statusCode())
                .isEqualTo(200);
    }

    @Test
    void adminCanListBookings() throws Exception {
        HttpResponse<String> response =
                get("/api/v1/bookings", jwt.validToken("ADMIN"));
        assertThat(response.statusCode()).isEqualTo(200);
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
