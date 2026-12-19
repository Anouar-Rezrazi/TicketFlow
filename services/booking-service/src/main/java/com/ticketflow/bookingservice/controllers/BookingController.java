package com.ticketflow.bookingservice.controllers;

import com.ticketflow.bookingservice.dto.BookedSeatsResponse;
import com.ticketflow.bookingservice.dto.BookingRequest;
import com.ticketflow.bookingservice.dto.BookingResponse;
import com.ticketflow.bookingservice.dto.PageResponse;
import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.service.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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
@Tag(name = "Bookings")
@RequestMapping("/api/v1/bookings")
public class BookingController {

    private final BookingService service;

    public BookingController(BookingService service) {
        this.service = service;
    }

    @Operation(summary = "Book seats for a published event")
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping
    ResponseEntity<BookingResponse> create(@Valid @RequestBody BookingRequest request) {
        Booking booking = service.create(request);
        String eventTitle = service.getEventTitle(booking.getEventId());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(booking.getId()).toUri();
        return ResponseEntity.created(location).body(BookingResponse.from(booking, eventTitle));
    }

    @Operation(summary = "Get one booking")
    @GetMapping("/{id}")
    BookingResponse get(@PathVariable Long id) {
        Booking booking = service.get(id);
        String eventTitle = service.getEventTitle(booking.getEventId());
        return BookingResponse.from(booking, eventTitle);
    }

    @Operation(summary = "List the bookings of a customer or of an event, newest first",
            description = "customerId wins if both are given. Without either, the page is empty.")
    @GetMapping
    PageResponse<BookingResponse> list(@RequestParam(required = false) Long customerId,
                                       @RequestParam(required = false) Long eventId,
                                       @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                       @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        Page<Booking> bookings;
        if (customerId != null) {
            bookings = service.listByCustomer(customerId, page, size);
        } else if (eventId != null) {
            bookings = service.listByEvent(eventId, page, size);
        } else {
            bookings = Page.empty(PageRequest.of(page, size)); // never list everybody's bookings
        }
        return PageResponse.from(bookings,
                b -> BookingResponse.from(b, service.getEventTitle(b.getEventId())));
    }

    /** Informative only: creating a booking does not check the capacity yet. */
    @Operation(summary = "Count the seats held by the active bookings of an event")
    @GetMapping("/booked-seats")
    BookedSeatsResponse bookedSeats(@RequestParam Long eventId) {
        return new BookedSeatsResponse(eventId, service.countBookedSeats(eventId));
    }
}
