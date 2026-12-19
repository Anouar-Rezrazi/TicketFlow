package com.ticketflow.bookingservice.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ticketflow.bookingservice.PostgresTestcontainersConfiguration;
import com.ticketflow.bookingservice.dto.BookingRequest;
import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.exceptions.EventServiceUnavailableException;
import com.ticketflow.bookingservice.service.BookingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@Import(PostgresTestcontainersConfiguration.class)
@SpringBootTest(properties = {"eureka.client.enabled=false",
        "spring.cloud.openfeign.circuitbreaker.enabled=false"})
@AutoConfigureMockMvc
class BookingControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    BookingService service;

    @Test
    void createBookingReturns201() throws Exception {
        Booking booking = new Booking(1L, 100L, 2);
        booking.confirm();
        when(service.create(any(BookingRequest.class))).thenReturn(booking);
        when(service.getEventTitle(1L)).thenReturn("Concert");

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":1,"customerId":100,"seats":2}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.eventId").value(1))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.eventTitle").value("Concert"));
    }

    /** TP5: when event-service is down, booking returns 503. */
    @Test
    void returns503WhenEventServiceIsDown() throws Exception {
        when(service.create(any(BookingRequest.class)))
                .thenThrow(new EventServiceUnavailableException());

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":1,"customerId":100,"seats":2}
                                """))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void returns404ForUnknownBooking() throws Exception {
        when(service.get(999L)).thenThrow(
                new com.ticketflow.bookingservice.exceptions.BookingNotFoundException(999L));

        mockMvc.perform(get("/api/v1/bookings/999"))
                .andExpect(status().isNotFound());
    }
}
