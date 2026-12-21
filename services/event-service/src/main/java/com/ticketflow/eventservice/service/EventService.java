package com.ticketflow.eventservice.service;

import com.ticketflow.eventservice.dto.EventRequest;
import com.ticketflow.eventservice.entities.Event;
import com.ticketflow.eventservice.entities.EventStatus;
import com.ticketflow.eventservice.exceptions.EventNotFoundException;
import com.ticketflow.eventservice.repos.EventRepo;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class EventService {

    private final EventRepo repo;

    public EventService(EventRepo repo) {
        this.repo = repo;
    }

    public Event create(EventRequest request) {
        return repo.save(new Event(request.title(), request.description(), request.venue(),
                request.startsAt(), request.price(), request.capacity()));
    }

    @Transactional(readOnly = true)
    public Event get(Long id) {
        return repo.findById(id).orElseThrow(() -> new EventNotFoundException(id));
    }

    /** Public read: a DRAFT is reported as not found, so its existence is not revealed. */
    @Transactional(readOnly = true)
    public Event getPublic(Long id) {
        Event event = get(id);
        if (event.getStatus() == EventStatus.DRAFT) {
            throw new EventNotFoundException(id);
        }
        return event;
    }

    /**
     * The public catalog: one page of PUBLISHED events that have not started yet, soonest first
     * (id breaks ties, so pages never overlap). Blank filters are ignored. An event that has
     * started stays readable by its id (its page says it has ended) but is no longer listed.
     */
    @Transactional(readOnly = true)
    public Page<Event> searchPublished(String q, String venue, int page, int size) {
        return repo.search(EventStatus.PUBLISHED, Instant.now(), venue.trim(), containsPattern(q),
                PageRequest.of(page, size, Sort.by("startsAt", "id")));
    }

    /** Venues of the events the catalog lists, so every venue filter finds something. */
    @Transactional(readOnly = true)
    public List<String> listPublishedVenues() {
        return repo.findVenues(EventStatus.PUBLISHED, Instant.now());
    }

    /** "50%" must match the text "50%", not "50 followed by anything": escape the LIKE wildcards. */
    private static String containsPattern(String q) {
        String escaped = q.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return "%" + escaped + "%";
    }

    public Event update(Long id, EventRequest request) {
        Event event = get(id);
        event.update(request.title(), request.description(), request.venue(),
                request.startsAt(), request.price(), request.capacity());
        return event;
    }

    public Event publish(Long id) {
        Event event = get(id);
        event.publish();
        return event;
    }

    public Event close(Long id) {
        Event event = get(id);
        event.close();
        return event;
    }
}
