package com.ticketflow.bookingservice.controllers;

import com.ticketflow.bookingservice.dto.BookedSeatsResponse;
import com.ticketflow.bookingservice.dto.BookingRequest;
import com.ticketflow.bookingservice.dto.BookingResponse;
import com.ticketflow.bookingservice.dto.PageResponse;
import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.service.BookingService;
import com.ticketflow.bookingservice.service.Caller;
import com.ticketflow.bookingservice.service.CurrentCustomer;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.net.URI;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@Tag(name = "Bookings")
@RequestMapping("/api/v1/bookings")
public class BookingController {

    /** Header that makes booking creation idempotent (IETF draft "The Idempotency-Key HTTP Header Field"). */
    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final BookingService service;
    private final CurrentCustomer currentCustomer;

    public BookingController(BookingService service, CurrentCustomer currentCustomer) {
        this.service = service;
        this.currentCustomer = currentCustomer;
    }

    @Operation(summary = "Hold seats for a published event",
            description = "Creates a PENDING booking that holds the seats until expiresAt (booking.hold.ttl). "
                    + "Send an Idempotency-Key header (e.g. a UUID) so that retrying the same request "
                    + "returns the same booking instead of creating a second one. The booking is made for the "
                    + "customer profile of the signed-in account; customerId may be left out.")
    @ApiResponse(responseCode = "201", description = "Created (or replayed for a known Idempotency-Key)",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "403", description = "customerId is not the signed-in account's profile")
    @ApiResponse(responseCode = "409", description = "Not enough seats left, the event is not bookable, "
            + "or the account has no customer profile yet")
    @ApiResponse(responseCode = "422", description = "Idempotency-Key reused with a different request")
    @PostMapping
    ResponseEntity<BookingResponse> create(
            @Valid @RequestBody BookingRequest request,
            @Parameter(description = "Unique value per booking attempt; reuse it only to retry that attempt")
            @RequestHeader(value = IDEMPOTENCY_KEY, required = false) @Size(min = 1, max = 100) String idempotencyKey,
            JwtAuthenticationToken auth) {
        Long customerId = currentCustomer.resolve(auth.getToken().getTokenValue(), request.customerId());
        Booking booking = service.create(request.withCustomerId(customerId), idempotencyKey,
                auth.getToken().getSubject());
        String eventTitle = service.getEventTitle(booking.getEventId());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(booking.getId()).toUri();
        return ResponseEntity.created(location).body(BookingResponse.from(booking, eventTitle));
    }

    @Operation(summary = "The bookings of the signed-in account, newest first")
    @GetMapping("/me")
    PageResponse<BookingResponse> mine(@RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                       @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                                       JwtAuthenticationToken auth) {
        return PageResponse.from(service.listMine(Caller.from(auth), page, size),
                b -> BookingResponse.from(b, service.getEventTitle(b.getEventId())));
    }

    @Operation(summary = "Get one booking",
            description = "Only the account that made it, or an administrator; anyone else gets 404.")
    @GetMapping("/{id}")
    BookingResponse get(@PathVariable Long id, JwtAuthenticationToken auth) {
        Booking booking = service.get(id, Caller.from(auth));
        String eventTitle = service.getEventTitle(booking.getEventId());
        return BookingResponse.from(booking, eventTitle);
    }

    @Operation(summary = "List the bookings of a customer or of an event, newest first (administrators)",
            description = "customerId wins if both are given. Without either, the page is empty. "
                    + "A customer uses GET /api/v1/bookings/me instead.")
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

    @Operation(summary = "Confirm a pending booking",
            description = "Stand-in for a successful payment. Confirming an already confirmed booking is harmless.")
    @ApiResponse(responseCode = "410", description = "The hold expired; its seats were released")
    @PostMapping("/{id}/confirm")
    BookingResponse confirm(@PathVariable Long id, JwtAuthenticationToken auth) {
        Booking booking = service.confirm(id, Caller.from(auth));
        return BookingResponse.from(booking, service.getEventTitle(booking.getEventId()));
    }

    @Operation(summary = "Cancel a booking and release its seats",
            description = "Cancelling an already cancelled booking is harmless.")
    @PostMapping("/{id}/cancel")
    BookingResponse cancel(@PathVariable Long id, JwtAuthenticationToken auth) {
        Booking booking = service.cancel(id, Caller.from(auth));
        return BookingResponse.from(booking, service.getEventTitle(booking.getEventId()));
    }

    /** Seats held by PENDING and CONFIRMED bookings; the same number the atomic inventory enforces. */
    @Operation(summary = "Count the seats held by the active bookings of an event")
    @GetMapping("/booked-seats")
    BookedSeatsResponse bookedSeats(@RequestParam Long eventId) {
        return new BookedSeatsResponse(eventId, service.countBookedSeats(eventId));
    }
}
