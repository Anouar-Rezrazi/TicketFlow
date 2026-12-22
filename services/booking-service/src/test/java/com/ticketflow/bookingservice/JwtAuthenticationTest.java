package com.ticketflow.bookingservice;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ticketflow.bookingservice.config.SecurityConfig;
import com.ticketflow.bookingservice.controllers.BookingController;
import com.ticketflow.bookingservice.dto.BookingRequest;
import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.service.BookingService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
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
    void customerCanCreateBooking() throws Exception {
        Booking booking = booking();
        when(bookingService.create(any(BookingRequest.class), any())).thenReturn(booking);
        when(bookingService.getEventTitle(1L)).thenReturn("Concert");

        mockMvc.perform(post("/api/v1/bookings")
                        .header("Authorization", "Bearer " + JWT.validToken("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":1,"customerId":100,"seats":2}
                                """))
                .andExpect(status().isCreated());
    }

    @Test
    void adminCanCreateBooking() throws Exception {
        Booking booking = booking();
        when(bookingService.create(any(BookingRequest.class), any())).thenReturn(booking);
        when(bookingService.getEventTitle(1L)).thenReturn("Concert");

        mockMvc.perform(post("/api/v1/bookings")
                        .header("Authorization", "Bearer " + JWT.validToken("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":1,"customerId":100,"seats":2}
                                """))
                .andExpect(status().isCreated());
    }

    @Test
    void organizerCannotCreateBooking() throws Exception {
        mockMvc.perform(post("/api/v1/bookings")
                        .header("Authorization", "Bearer " + JWT.validToken("ORGANIZER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":1,"customerId":100,"seats":2}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void bookingCreationRejectsJwtWithoutRealmRoles() throws Exception {
        mockMvc.perform(post("/api/v1/bookings")
                        .header("Authorization", "Bearer " + JWT.noRolesToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":1,"customerId":100,"seats":2}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsWrongRole() throws Exception {
        mockMvc.perform(get("/api/v1/bookings/1")
                        .header("Authorization", "Bearer " + JWT.validToken("ORGANIZER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsValidJwtWithoutRealmRoles() throws Exception {
        mockMvc.perform(get("/api/v1/bookings/1")
                        .header("Authorization", "Bearer " + JWT.noRolesToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminGetsCustomerAccess() throws Exception {
        Booking booking = booking();
        when(bookingService.get(1L)).thenReturn(booking);
        when(bookingService.getEventTitle(1L)).thenReturn("Concert");

        mockMvc.perform(get("/api/v1/bookings/1")
                        .header("Authorization", "Bearer " + JWT.validToken("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void customerCanListBookings() throws Exception {
        mockMvc.perform(get("/api/v1/bookings")
                        .header("Authorization", "Bearer " + JWT.validToken("CUSTOMER")))
                .andExpect(status().isOk());
    }

    @Test
    void adminCanListBookings() throws Exception {
        mockMvc.perform(get("/api/v1/bookings")
                        .header("Authorization", "Bearer " + JWT.validToken("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void organizerCannotListBookings() throws Exception {
        mockMvc.perform(get("/api/v1/bookings")
                        .header("Authorization", "Bearer " + JWT.validToken("ORGANIZER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void bookingListRejectsJwtWithoutRealmRoles() throws Exception {
        mockMvc.perform(get("/api/v1/bookings")
                        .header("Authorization", "Bearer " + JWT.noRolesToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void bookedSeatsIsPublic() throws Exception {
        when(bookingService.countBookedSeats(1L)).thenReturn(3L);

        mockMvc.perform(get("/api/v1/bookings/booked-seats").param("eventId", "1"))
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

    private static Booking booking() {
        Booking booking = new Booking(1L, 100L, 2);
        booking.confirm();
        return booking;
    }
}
