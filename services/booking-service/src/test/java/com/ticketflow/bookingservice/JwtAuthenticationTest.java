package com.ticketflow.bookingservice;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ticketflow.bookingservice.config.SecurityConfig;
import com.ticketflow.bookingservice.controllers.BookingController;
import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.service.BookingService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(BookingController.class)
@Import(SecurityConfig.class)
class JwtAuthenticationTest {

    private static final JwtTestSupport JWT = JwtTestSupport.start();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BookingService bookingService;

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

    @Test
    void acceptsValidJwt() throws Exception {
        Booking booking = new Booking(1L, 100L, 2);
        booking.confirm();
        when(bookingService.get(1L)).thenReturn(booking);
        when(bookingService.getEventTitle(1L)).thenReturn("Concert");

        mockMvc.perform(get("/api/v1/bookings/1")
                        .header("Authorization", "Bearer " + JWT.validToken()))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsMissingJwt() throws Exception {
        mockMvc.perform(get("/api/v1/bookings/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsMalformedJwt() throws Exception {
        mockMvc.perform(get("/api/v1/bookings/1")
                        .header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsExpiredJwt() throws Exception {
        mockMvc.perform(get("/api/v1/bookings/1")
                        .header("Authorization", "Bearer " + JWT.expiredToken()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsJwtWithWrongAudience() throws Exception {
        mockMvc.perform(get("/api/v1/bookings/1")
                        .header("Authorization", "Bearer " + JWT.wrongAudienceToken()))
                .andExpect(status().isUnauthorized());
    }
}
