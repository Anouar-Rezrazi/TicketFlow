package com.ticketflow.bookingservice.controllers;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ticketflow.bookingservice.JwtTestSupport;
import com.ticketflow.bookingservice.PostgresTestcontainersConfiguration;
import com.ticketflow.bookingservice.client.CustomerClient;
import com.ticketflow.bookingservice.client.EventClient;
import com.ticketflow.bookingservice.dto.CustomerResponse;
import com.ticketflow.bookingservice.dto.EventResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Step-10: a customer sees and changes only their own bookings, against a real (throwaway)
 * PostgreSQL. event-service and customer-service are replaced by stand-ins.
 */
@Import(PostgresTestcontainersConfiguration.class)
@SpringBootTest(properties = {"eureka.client.enabled=false",
        "spring.cloud.openfeign.circuitbreaker.enabled=false"})
@AutoConfigureMockMvc
class BookingOwnershipTest {

    private static final JwtTestSupport JWT = JwtTestSupport.start();

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    EventClient eventClient;

    @MockitoBean
    CustomerClient customerClient;

    /** A signed-in account: its token, and the customer profile customer-service knows for it. */
    private record Account(String token) {
        MockHttpServletRequestBuilder sign(MockHttpServletRequestBuilder request) {
            return request.header("Authorization", "Bearer " + token);
        }
    }

    private Account alice;
    private Account bob;
    private Account admin;
    private long aliceCustomerId;

    @DynamicPropertySource
    static void jwtProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", JWT::jwkSetUri);
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> JwtTestSupport.ISSUER);
        registry.add("ticketflow.security.jwt.audience", () -> JwtTestSupport.AUDIENCE);
    }

    @AfterAll
    static void stopJwtServer() {
        JWT.stop();
    }

    private Account account(String role, Long customerId) {
        String sub = UUID.randomUUID().toString();
        Account account = new Account(JWT.tokenFor(sub, sub + "@example.com", true, role));
        Optional<CustomerResponse> profile = Optional.ofNullable(customerId).map(CustomerResponse::new);
        when(customerClient.me("Bearer " + account.token())).thenReturn(profile);
        return account;
    }

    @BeforeEach
    void accountsAndAnEventOnSale() {
        // Unique customer ids per test, since the database is shared by the tests of this class.
        aliceCustomerId = System.nanoTime();
        alice = account("CUSTOMER", aliceCustomerId);
        bob = account("CUSTOMER", aliceCustomerId + 1);
        admin = account("ADMIN", null);
        when(eventClient.findEvent(anyLong())).thenReturn(Optional.of(new EventResponse(
                7L, "Concert", "Rabat", Instant.now().plus(30, ChronoUnit.DAYS),
                BigDecimal.TEN, 1_000, "PUBLISHED")));
    }

    private long book(Account account) throws Exception {
        String json = mockMvc.perform(account.sign(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":7,"seats":1}
                                """)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    @Test
    void aBookingIsMadeForTheSignedInAccountsOwnProfile() throws Exception {
        mockMvc.perform(alice.sign(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":7,"seats":2}
                                """)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(aliceCustomerId))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void bookingForSomeoneElsesProfileIsForbidden() throws Exception {
        mockMvc.perform(alice.sign(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":7,"customerId":%d,"seats":1}
                                """.formatted(aliceCustomerId + 1))))
                .andExpect(status().isForbidden());
    }

    @Test
    void anAccountWithoutAProfileMustCreateOneFirst() throws Exception {
        Account newcomer = account("CUSTOMER", null);

        mockMvc.perform(newcomer.sign(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":7,"seats":1}
                                """)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("No customer profile"));
    }

    @Test
    void customerServiceDownMeans503() throws Exception {
        Account unlucky = new Account(JWT.tokenFor("x-" + UUID.randomUUID(), null, false, "CUSTOMER"));
        when(customerClient.me("Bearer " + unlucky.token())).thenReturn(null); // the fallback's answer

        mockMvc.perform(unlucky.sign(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":7,"seats":1}
                                """)))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void anotherCustomerCannotSeeConfirmOrCancelIt() throws Exception {
        long id = book(alice);

        // 404, not 403: bob must not even learn that booking `id` exists.
        mockMvc.perform(bob.sign(get("/api/v1/bookings/{id}", id))).andExpect(status().isNotFound());
        mockMvc.perform(bob.sign(post("/api/v1/bookings/{id}/confirm", id))).andExpect(status().isNotFound());
        mockMvc.perform(bob.sign(post("/api/v1/bookings/{id}/cancel", id))).andExpect(status().isNotFound());

        mockMvc.perform(alice.sign(get("/api/v1/bookings/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
        mockMvc.perform(alice.sign(post("/api/v1/bookings/{id}/confirm", id)))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    void myBookingsListsOnlyMine() throws Exception {
        book(alice);
        book(alice);
        book(bob);

        mockMvc.perform(alice.sign(get("/api/v1/bookings/me")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].customerId").value(aliceCustomerId));
        mockMvc.perform(bob.sign(get("/api/v1/bookings/me")))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void anAdministratorCanSeeAndCancelAnyBooking() throws Exception {
        long id = book(alice);

        mockMvc.perform(admin.sign(get("/api/v1/bookings/{id}", id))).andExpect(status().isOk());
        mockMvc.perform(admin.sign(get("/api/v1/bookings").param("customerId", String.valueOf(aliceCustomerId))))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(admin.sign(post("/api/v1/bookings/{id}/cancel", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }
}
