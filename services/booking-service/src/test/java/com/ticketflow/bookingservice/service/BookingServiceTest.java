package com.ticketflow.bookingservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.ticketflow.bookingservice.client.EventClient;
import com.ticketflow.bookingservice.dto.BookingRequest;
import com.ticketflow.bookingservice.dto.EventResponse;
import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.entities.BookingStatus;
import com.ticketflow.bookingservice.exceptions.EventNotAvailableException;
import com.ticketflow.bookingservice.exceptions.EventServiceUnavailableException;
import com.ticketflow.bookingservice.repos.BookingRepo;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    @Mock
    BookingRepo repo;

    @Mock
    EventClient eventClient;

    @InjectMocks
    BookingService service;

    private final BookingRequest request = new BookingRequest(1L, 100L, 2);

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
    void createBookingForPublishedEvent() {
        when(eventClient.findEvent(1L)).thenReturn(Optional.of(publishedEvent()));
        when(repo.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

        Booking booking = service.create(request);

        assertThat(booking.getEventId()).isEqualTo(1L);
        assertThat(booking.getCustomerId()).isEqualTo(100L);
        assertThat(booking.getSeats()).isEqualTo(2);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void rejectsBookingForClosedEvent() {
        when(eventClient.findEvent(1L)).thenReturn(Optional.of(closedEvent()));

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(EventNotAvailableException.class);
    }

    @Test
    void rejectsBookingForAnEventThatHasStarted() {
        when(eventClient.findEvent(1L)).thenReturn(Optional.of(startedEvent()));

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(EventNotAvailableException.class)
                .hasMessage("Event 1 has already started");
    }

    /** TP5: when event-service is down, the fallback returns null → 503. */
    @Test
    void throwsWhenEventServiceIsUnavailable() {
        when(eventClient.findEvent(1L)).thenReturn(null);

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(EventServiceUnavailableException.class);
    }

    /** The public endpoint answers 404 for a draft or an unknown id: 409, never 503. */
    @Test
    void rejectsBookingForAnEventThatIsNotPublic() {
        when(eventClient.findEvent(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(EventNotAvailableException.class)
                .hasMessage("Event 1 is not available for booking");
    }
}
