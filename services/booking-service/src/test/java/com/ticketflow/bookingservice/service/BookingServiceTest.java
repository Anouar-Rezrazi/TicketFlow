package com.ticketflow.bookingservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ticketflow.bookingservice.client.EventClient;
import com.ticketflow.bookingservice.dto.BookingRequest;
import com.ticketflow.bookingservice.dto.EventResponse;
import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.entities.BookingStatus;
import com.ticketflow.bookingservice.exceptions.BookingExpiredException;
import com.ticketflow.bookingservice.exceptions.EventNotAvailableException;
import com.ticketflow.bookingservice.exceptions.EventServiceUnavailableException;
import com.ticketflow.bookingservice.exceptions.IdempotencyKeyReusedException;
import com.ticketflow.bookingservice.exceptions.NotEnoughSeatsException;
import com.ticketflow.bookingservice.repos.BookingRepo;
import com.ticketflow.bookingservice.repos.EventInventoryRepo;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");
    private static final Duration TTL = Duration.ofMinutes(10);

    @Mock
    BookingRepo repo;

    @Mock
    EventInventoryRepo inventory;

    @Mock
    EventClient eventClient;

    BookingService service;

    private final BookingRequest request = new BookingRequest(1L, 100L, 2);
    private static final String KEY = "key-1";

    @BeforeEach
    void setUp() {
        service = new BookingService(repo, inventory, eventClient, TTL, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private EventResponse publishedEvent() {
        return new EventResponse(1L, "Concert", "Casablanca",
                Instant.now().plus(30, ChronoUnit.DAYS), new BigDecimal("150.00"), 500, "PUBLISHED");
    }

    private EventResponse startedEvent() {
        return new EventResponse(1L, "Concert", "Casablanca",
                Instant.now().minus(5, ChronoUnit.MINUTES), new BigDecimal("150.00"), 500, "PUBLISHED");
    }

    private EventResponse closedEvent() {
        return new EventResponse(1L, "Concert", "Casablanca",
                Instant.now().plus(30, ChronoUnit.DAYS), new BigDecimal("150.00"), 500, "CLOSED");
    }

    @Test
    void createPlacesATemporaryHoldForAPublishedEvent() {
        when(eventClient.findEvent(1L)).thenReturn(Optional.of(publishedEvent()));
        when(inventory.reserve(1L, 500, 2)).thenReturn(1);
        when(repo.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

        Booking booking = service.create(request);

        assertThat(booking.getEventId()).isEqualTo(1L);
        assertThat(booking.getCustomerId()).isEqualTo(100L);
        assertThat(booking.getSeats()).isEqualTo(2);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(booking.getExpiresAt()).isEqualTo(NOW.plus(TTL));
    }

    @Test
    void refusesWhenTheAtomicReservationFindsNotEnoughSeats() {
        when(eventClient.findEvent(1L)).thenReturn(Optional.of(publishedEvent()));
        when(inventory.reserve(1L, 500, 2)).thenReturn(0);

        assertThatThrownBy(() -> service.create(request)).isInstanceOf(NotEnoughSeatsException.class);
        verify(repo, never()).save(any());
    }

    @Test
    void replayOfAKnownIdempotencyKeyReturnsTheFirstBookingWithoutReservingAgain() {
        Booking first = new Booking(1L, 100L, 2, NOW.plus(TTL), "key-1");
        when(repo.findByCustomerIdAndIdempotencyKey(100L, "key-1")).thenReturn(Optional.of(first));

        Booking replay = service.create(request, "key-1");

        assertThat(replay).isSameAs(first);
        verify(eventClient, never()).findEvent(anyLong());
        verify(inventory, never()).reserve(anyLong(), anyInt(), anyInt());
        verify(repo, never()).save(any());
    }

    @Test
    void rejectsAnIdempotencyKeyReusedForADifferentRequest() {
        Booking first = new Booking(1L, 100L, 5, NOW.plus(TTL), "key-1");
        when(repo.findByCustomerIdAndIdempotencyKey(100L, "key-1")).thenReturn(Optional.of(first));

        assertThatThrownBy(() -> service.create(request, "key-1"))
                .isInstanceOf(IdempotencyKeyReusedException.class);
    }

    @Test
    void confirmingARunningHoldConfirmsIt() {
        Booking hold = new Booking(1L, 100L, 2, NOW.plusSeconds(60), null);
        when(repo.findByIdForUpdate(9L)).thenReturn(Optional.of(hold));

        assertThat(service.confirm(9L).getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        verify(inventory, never()).release(anyLong(), anyInt());
    }

    @Test
    void confirmingAnExpiredHoldExpiresItAndReleasesTheSeats() {
        Booking hold = new Booking(1L, 100L, 2, NOW.minusSeconds(1), null);
        when(repo.findByIdForUpdate(9L)).thenReturn(Optional.of(hold));
        when(inventory.release(1L, 2)).thenReturn(1);

        assertThatThrownBy(() -> service.confirm(9L)).isInstanceOf(BookingExpiredException.class);
        assertThat(hold.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        verify(inventory).release(1L, 2);
    }

    @Test
    void cancellingReleasesTheSeatsOnlyOnce() {
        Booking hold = new Booking(1L, 100L, 2, NOW.plusSeconds(60), null);
        when(repo.findByIdForUpdate(9L)).thenReturn(Optional.of(hold));
        when(inventory.release(1L, 2)).thenReturn(1);

        service.cancel(9L);
        service.cancel(9L); // second cancel is a no-op

        assertThat(hold.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        verify(inventory).release(1L, 2);
    }

    @Test
    void expiryJobExpiresOverdueHoldsAndReleasesTheirSeats() {
        Booking a = new Booking(1L, 100L, 2, NOW.minusSeconds(5), null);
        Booking b = new Booking(1L, 101L, 3, NOW.minusSeconds(1), null);
        when(repo.lockExpiredHolds(NOW, 100)).thenReturn(List.of(a, b));
        when(inventory.release(anyLong(), anyInt())).thenReturn(1);

        assertThat(service.expireOverdueHolds(100)).isEqualTo(2);
        assertThat(a.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(b.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        verify(inventory).release(1L, 2);
        verify(inventory).release(1L, 3);
    }

    @Test
    void rejectsBookingForClosedEvent() {
        when(eventClient.findEvent(1L)).thenReturn(Optional.of(closedEvent()));

        assertThatThrownBy(() -> service.create(request, KEY))
                .isInstanceOf(EventNotAvailableException.class);
    }

    @Test
    void rejectsBookingForAnEventThatHasStarted() {
        when(eventClient.findEvent(1L)).thenReturn(Optional.of(startedEvent()));

        assertThatThrownBy(() -> service.create(request, KEY))
                .isInstanceOf(EventNotAvailableException.class)
                .hasMessage("Event 1 has already started");
    }

    /** TP5: when event-service is down, the fallback returns null → 503. */
    @Test
    void throwsWhenEventServiceIsUnavailable() {
        when(eventClient.findEvent(1L)).thenReturn(null);

        assertThatThrownBy(() -> service.create(request, KEY))
                .isInstanceOf(EventServiceUnavailableException.class);
    }

    /** The public endpoint answers 404 for a draft or an unknown id: 409, never 503. */
    @Test
    void rejectsBookingForAnEventThatIsNotPublic() {
        when(eventClient.findEvent(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(request, KEY))
                .isInstanceOf(EventNotAvailableException.class)
                .hasMessage("Event 1 is not available for booking");
    }
}
