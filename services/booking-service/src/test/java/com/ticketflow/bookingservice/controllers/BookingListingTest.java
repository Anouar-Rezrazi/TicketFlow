package com.ticketflow.bookingservice.controllers;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ticketflow.bookingservice.JwtTestSupport;
import com.ticketflow.bookingservice.PostgresTestcontainersConfiguration;
import com.ticketflow.bookingservice.client.EventClient;
import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.repos.BookingRepo;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Pagination, seat count and OpenAPI contract, against a real (throwaway) PostgreSQL. */
@Import(PostgresTestcontainersConfiguration.class)
@SpringBootTest(properties = {"eureka.client.enabled=false",
        "spring.cloud.openfeign.circuitbreaker.enabled=false"})
@AutoConfigureMockMvc
class BookingListingTest {

    private static final JwtTestSupport JWT = JwtTestSupport.start();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    BookingRepo repo;

    @MockitoBean
    EventClient eventClient;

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

    private static MockHttpServletRequestBuilder authenticated(MockHttpServletRequestBuilder request) {
        // Listing by customer or by event is for administrators (step-10).
        return request.header("Authorization", "Bearer " + JWT.validToken("ADMIN"));
    }

    @BeforeEach
    void threeBookingsOneCancelled() {
        repo.deleteAll();
        repo.save(new Booking(7L, 100L, 1));
        repo.save(new Booking(7L, 100L, 2));
        Booking cancelled = new Booking(7L, 100L, 4);
        cancelled.cancel();
        repo.save(cancelled);
    }

    @Test
    void listsOnePageNewestFirst() throws Exception {
        mockMvc.perform(authenticated(get("/api/v1/bookings")
                        .param("customerId", "100").param("size", "2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].seats").value(4))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        mockMvc.perform(authenticated(get("/api/v1/bookings")
                        .param("eventId", "7").param("size", "2").param("page", "1")))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].seats").value(1));
    }

    @Test
    void listsNothingWithoutAFilterAndRejectsAnOversizedPage() throws Exception {
        mockMvc.perform(authenticated(get("/api/v1/bookings")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(authenticated(get("/api/v1/bookings").param("size", "101")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void countsTheSeatsOfActiveBookingsOnly() throws Exception {
        mockMvc.perform(authenticated(get("/api/v1/bookings/booked-seats").param("eventId", "7")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seats").value(3));
        mockMvc.perform(authenticated(get("/api/v1/bookings/booked-seats").param("eventId", "8")))
                .andExpect(jsonPath("$.seats").value(0));
    }

    @Test
    void publishesItsOpenApiContract() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.version").value("v1"))
                .andExpect(jsonPath("$.paths['/api/v1/bookings'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/bookings'].post.responses['201'].content").exists());
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }
}
