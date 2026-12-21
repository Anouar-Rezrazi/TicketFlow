package com.ticketflow.eventservice.controllers;

import com.ticketflow.eventservice.dto.EventRequest;
import com.ticketflow.eventservice.dto.EventResponse;
import com.ticketflow.eventservice.dto.PageResponse;
import com.ticketflow.eventservice.service.EventService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@Tag(name = "Events")
@RequestMapping("/api/v1/events")
public class EventController {

    private final EventService service;

    public EventController(EventService service) {
        this.service = service;
    }

    @Operation(summary = "Create an event, always as a DRAFT")
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping
    ResponseEntity<EventResponse> create(@Valid @RequestBody EventRequest request) {
        EventResponse created = EventResponse.from(service.create(request));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    /** Public detail: a DRAFT answers 404, exactly like an event that does not exist. */
    @Operation(summary = "Public detail of an event; a draft answers 404")
    @GetMapping("/{id}")
    EventResponse get(@PathVariable Long id) {
        return EventResponse.from(service.getPublic(id));
    }

    /**
     * Any status, drafts included: for the back-office and booking-service.
     * Must be restricted to those callers once security (step-08) is in place.
     */
    @Operation(summary = "Read an event whatever its status (back-office, booking-service)")
    @GetMapping("/admin/{id}")
    EventResponse getForManagement(@PathVariable Long id) {
        return EventResponse.from(service.get(id));
    }

    /** Public catalog: PUBLISHED events only, soonest first. The order is fixed. */
    @Operation(summary = "Search the published events, soonest first",
            description = "q looks in the title, venue and description; venue is an exact match. Case is ignored.")
    @GetMapping({"", "/"})
    PageResponse<EventResponse> list(@RequestParam(defaultValue = "") @Size(max = 100) String q,
                                     @RequestParam(defaultValue = "") @Size(max = 255) String venue,
                                     @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                     @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.from(service.searchPublished(q, venue, page, size), EventResponse::from);
    }

    @Operation(summary = "List the venues that have published events")
    @GetMapping("/venues")
    List<String> venues() {
        return service.listPublishedVenues();
    }

    @Operation(summary = "Update an event")
    @PutMapping("/{id}")
    EventResponse update(@PathVariable Long id, @Valid @RequestBody EventRequest request) {
        return EventResponse.from(service.update(id, request));
    }

    @Operation(summary = "Publish a draft")
    @PostMapping("/{id}/publish")
    EventResponse publish(@PathVariable Long id) {
        return EventResponse.from(service.publish(id));
    }

    @Operation(summary = "Close a published event")
    @PostMapping("/{id}/close")
    EventResponse close(@PathVariable Long id) {
        return EventResponse.from(service.close(id));
    }
}
