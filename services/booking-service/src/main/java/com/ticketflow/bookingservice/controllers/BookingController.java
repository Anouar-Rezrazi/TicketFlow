package com.ticketflow.bookingservice.controllers;

import com.ticketflow.bookingservice.dto.BookingRequest;
import com.ticketflow.bookingservice.dto.BookingResponse;
import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.service.BookingService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService service;

    public BookingController(BookingService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<BookingResponse> create(@Valid @RequestBody BookingRequest request) {
        Booking booking = service.create(request);
        String eventTitle = service.getEventTitle(booking.getEventId());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(booking.getId()).toUri();
        return ResponseEntity.created(location).body(BookingResponse.from(booking, eventTitle));
    }

    @GetMapping("/{id}")
    BookingResponse get(@PathVariable Long id) {
        Booking booking = service.get(id);
        String eventTitle = service.getEventTitle(booking.getEventId());
        return BookingResponse.from(booking, eventTitle);
    }

    @GetMapping
    List<BookingResponse> list(@RequestParam(required = false) Long customerId,
                               @RequestParam(required = false) Long eventId) {
        List<Booking> bookings;
        if (customerId != null) {
            bookings = service.listByCustomer(customerId);
        } else if (eventId != null) {
            bookings = service.listByEvent(eventId);
        } else {
            bookings = service.listByCustomer(0L); // empty list for safety
        }
        return bookings.stream()
                .map(b -> BookingResponse.from(b, service.getEventTitle(b.getEventId())))
                .toList();
    }
}
