package com.ticketflow.eventservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ticketflow.eventservice.dto.EventRequest;
import com.ticketflow.eventservice.entities.Event;
import com.ticketflow.eventservice.entities.EventStatus;
import com.ticketflow.eventservice.exceptions.EventNotFoundException;
import com.ticketflow.eventservice.repos.EventRepo;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    @Mock
    EventRepo repo;

    @InjectMocks
    EventService service;

    private final EventRequest request = new EventRequest("Concert", "Live", "Casablanca",
            Instant.now().plus(30, ChronoUnit.DAYS), new BigDecimal("150.00"), 100);

    @Test
    void createSavesADraft() {
        when(repo.save(any(Event.class))).thenAnswer(inv -> inv.getArgument(0));

        Event saved = service.create(request);

        assertThat(saved.getStatus()).isEqualTo(EventStatus.DRAFT);
        assertThat(saved.getTitle()).isEqualTo("Concert");
        verify(repo).save(any(Event.class));
    }

    @Test
    void getThrowsWhenTheEventDoesNotExist() {
        when(repo.findById(42L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(42L)).isInstanceOf(EventNotFoundException.class);
    }

    @Test
    void getPublicHidesADraftButReturnsPublishedAndClosedEvents() {
        Event event = new Event("Concert", "Live", "Casablanca",
                Instant.now().plus(30, ChronoUnit.DAYS), new BigDecimal("150.00"), 100);
        when(repo.findById(1L)).thenReturn(Optional.of(event));

        assertThatThrownBy(() -> service.getPublic(1L)).isInstanceOf(EventNotFoundException.class);
        assertThat(service.get(1L)).isSameAs(event);

        event.publish();
        assertThat(service.getPublic(1L)).isSameAs(event);

        event.close();
        assertThat(service.getPublic(1L)).isSameAs(event);
    }

    @Test
    void publishMovesTheEventToPublished() {
        Event event = new Event("Concert", "Live", "Casablanca",
                Instant.now().plus(30, ChronoUnit.DAYS), new BigDecimal("150.00"), 100);
        when(repo.findById(1L)).thenReturn(Optional.of(event));

        assertThat(service.publish(1L).getStatus()).isEqualTo(EventStatus.PUBLISHED);
    }

    @Test
    void anEventWhoseStartHasPassedCannotBePublished() {
        Event event = new Event("Concert", "Live", "Casablanca",
                Instant.now().minus(1, ChronoUnit.MINUTES), new BigDecimal("150.00"), 100);
        when(repo.findById(1L)).thenReturn(Optional.of(event));

        assertThatThrownBy(() -> service.publish(1L))
                .hasMessage("An event that has already started cannot be published");
        assertThat(event.getStatus()).isEqualTo(EventStatus.DRAFT);
    }

    @Test
    void searchTrimsTheFiltersAndEscapesLikeWildcards() {
        when(repo.search(any(), any(), any(), any(), any())).thenReturn(Page.empty());

        service.searchPublished(" 50%_off! ", "  Rabat ", 2, 10);

        // "now" is the current time, so events that have started are left out
        Instant before = Instant.now();
        verify(repo).search(eq(EventStatus.PUBLISHED),
                argThat(now -> !now.isBefore(before.minusSeconds(5)) && !now.isAfter(Instant.now())),
                eq("Rabat"), eq("%50!%!_off!!%"), eq(PageRequest.of(2, 10, Sort.by("startsAt", "id"))));
    }
}
