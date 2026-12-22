package com.ticketflow.bookingservice.service;

import com.ticketflow.bookingservice.client.EventClient;
import com.ticketflow.bookingservice.dto.BookingRequest;
import com.ticketflow.bookingservice.dto.EventResponse;
import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.entities.BookingStatus;
import com.ticketflow.bookingservice.exceptions.BookingExpiredException;
import com.ticketflow.bookingservice.exceptions.BookingNotFoundException;
import com.ticketflow.bookingservice.exceptions.EventNotAvailableException;
import com.ticketflow.bookingservice.exceptions.EventServiceUnavailableException;
import com.ticketflow.bookingservice.exceptions.IdempotencyKeyReusedException;
import com.ticketflow.bookingservice.exceptions.NotEnoughSeatsException;
import com.ticketflow.bookingservice.repos.BookingRepo;
import com.ticketflow.bookingservice.repos.EventInventoryRepo;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);

    /** The id breaks ties, so pages never overlap. */
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    /** States whose seats are counted as taken. */
    private static final EnumSet<BookingStatus> HOLDING_SEATS = EnumSet.of(BookingStatus.PENDING, BookingStatus.CONFIRMED);

    private final BookingRepo repo;
    private final EventInventoryRepo inventory;
    private final EventClient eventClient;
    private final Duration holdTtl;
    private final Clock clock;

    @Autowired
    public BookingService(BookingRepo repo, EventInventoryRepo inventory, EventClient eventClient,
                          @Value("${booking.hold.ttl:PT10M}") Duration holdTtl) {
        this(repo, inventory, eventClient, holdTtl, Clock.systemUTC());
    }

    /** Lets tests control the hold duration and the clock. */
    public BookingService(BookingRepo repo, EventInventoryRepo inventory, EventClient eventClient,
                          Duration holdTtl, Clock clock) {
        this.repo = repo;
        this.inventory = inventory;
        this.eventClient = eventClient;
        this.holdTtl = holdTtl;
        this.clock = clock;
    }

    /** Same as {@link #create(BookingRequest, String)} without idempotency. */
    public Booking create(BookingRequest request) {
        return create(request, null);
    }

    /**
     * Places a temporary hold on seats: the booking is PENDING until {@code now + booking.hold.ttl}.
     * <ol>
     *   <li><b>Idempotency</b>: if this customer already sent this Idempotency-Key, the booking created
     *       the first time is returned and nothing new is created.</li>
     *   <li>The event must be public, PUBLISHED and not started yet (OpenFeign, TP4); 503 if event-service is down (TP5).</li>
     *   <li><b>Atomic inventory</b>: the seats are taken by one conditional UPDATE, so two customers can
     *       never both get the last seat and the stock never goes negative.</li>
     * </ol>
     *
     * @param idempotencyKey value of the Idempotency-Key header, or null
     */
    public Booking create(BookingRequest request, String idempotencyKey) {
        return create(request, idempotencyKey, null);
    }

    /**
     * Same as {@link #create(BookingRequest, String)}, for the account {@code ownerId} (step-10).
     * {@code request.customerId()} must already be that account's profile (see {@link CurrentCustomer}).
     */
    public Booking create(BookingRequest request, String idempotencyKey, String ownerId) {
        // 1) Fast path: a retry of a request that already succeeded.
        Optional<Booking> replay = findReplay(request, idempotencyKey);
        if (replay.isPresent()) {
            return replay.get();
        }

        // 2) The event must be bookable.
        Optional<EventResponse> found = eventClient.findEvent(request.eventId());
        if (found == null) { // TP5: fallback when event-service is unreachable or the circuit is open
            throw new EventServiceUnavailableException();
        }
        // TP4: a draft and an unknown id look the same from here (404 on the public endpoint),
        // so neither is revealed to the caller.
        EventResponse event = found.orElseThrow(() -> new EventNotAvailableException(
                "Event " + request.eventId() + " is not available for booking"));
        if (!"PUBLISHED".equals(event.status())) {
            throw new EventNotAvailableException(
                    "Event " + request.eventId() + " is not available for booking (status: " + event.status() + ")");
        }
        // Nothing closes an event when it starts, so the date is checked here too.
        if (event.startsAt() != null && !event.startsAt().isAfter(Instant.now())) {
            throw new EventNotAvailableException("Event " + request.eventId() + " has already started");
        }

        // 3) Lock this event's stock row until commit (created on the first booking of the event).
        inventory.createIfMissing(request.eventId(), event.capacity());
        inventory.lockByEventId(request.eventId());

        // 4) Check the key again under the lock: a concurrent copy of this request may have
        //    committed while we were waiting. It will then be visible here.
        replay = findReplay(request, idempotencyKey);
        if (replay.isPresent()) {
            return replay.get();
        }

        // 5) Take the seats atomically, or fail without touching anything.
        if (inventory.reserve(request.eventId(), event.capacity(), request.seats()) == 0) {
            throw new NotEnoughSeatsException(request.eventId(), request.seats());
        }

        Instant expiresAt = clock.instant().plus(holdTtl);
        Booking booking = new Booking(request.eventId(), request.customerId(), request.seats(), expiresAt, idempotencyKey,
                ownerId);
        return repo.save(booking);
    }

    private Optional<Booking> findReplay(BookingRequest request, String idempotencyKey) {
        if (idempotencyKey == null) {
            return Optional.empty();
        }
        Optional<Booking> existing = repo.findByCustomerIdAndIdempotencyKey(request.customerId(), idempotencyKey);
        existing.ifPresent(b -> {
            if (!b.sameRequestAs(request.eventId(), request.customerId(), request.seats())) {
                throw new IdempotencyKeyReusedException(idempotencyKey);
            }
        });
        return existing;
    }

    /**
     * Confirms a PENDING booking (stand-in for a successful payment until payment-service exists).
     * Confirming twice is harmless: an already CONFIRMED booking is returned as is.
     * A hold that ran out is expired here (its seats are released and that is committed),
     * then the caller gets 410 Gone.
     */
    @Transactional(noRollbackFor = BookingExpiredException.class)
    public Booking confirm(Long id) {
        return confirm(id, null);
    }

    /** {@link #confirm(Long)} for its owner or an administrator only; anyone else gets 404. */
    @Transactional(noRollbackFor = BookingExpiredException.class)
    public Booking confirm(Long id, Caller caller) {
        Booking booking = lockVisible(id, caller);
        if (booking.getStatus() == BookingStatus.CONFIRMED) {
            return booking; // idempotent
        }
        if (booking.isHoldExpired(clock.instant())) {
            expire(booking);
            throw new BookingExpiredException(id);
        }
        if (booking.getStatus() == BookingStatus.EXPIRED) {
            throw new BookingExpiredException(id);
        }
        booking.confirm();
        return booking;
    }

    /** Cancels a PENDING or CONFIRMED booking and gives its seats back. Cancelling twice is harmless. */
    public Booking cancel(Long id) {
        return cancel(id, null);
    }

    /** {@link #cancel(Long)} for its owner or an administrator only; anyone else gets 404. */
    public Booking cancel(Long id, Caller caller) {
        Booking booking = lockVisible(id, caller);
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            return booking; // idempotent
        }
        booking.cancel();
        releaseSeats(booking);
        return booking;
    }

    /**
     * Expires up to {@code batchSize} holds whose deadline has passed and gives their seats back.
     * Called by {@link com.ticketflow.bookingservice.scheduling.BookingExpiryJob}.
     *
     * @return the number of bookings expired
     */
    public int expireOverdueHolds(int batchSize) {
        List<Booking> overdue = repo.lockExpiredHolds(clock.instant(), batchSize);
        overdue.forEach(this::expire);
        if (!overdue.isEmpty()) {
            log.info("Expired {} booking hold(s) and released their seats", overdue.size());
        }
        return overdue.size();
    }

    private void expire(Booking booking) {
        booking.expire();
        releaseSeats(booking);
    }

    private void releaseSeats(Booking booking) {
        if (inventory.release(booking.getEventId(), booking.getSeats()) == 0) {
            // Only possible for bookings older than the inventory table, never for new ones.
            log.warn("Inventory of event {} had fewer than {} reserved seats while releasing booking {}",
                    booking.getEventId(), booking.getSeats(), booking.getId());
        }
    }

    @Transactional(readOnly = true)
    public Booking get(Long id) {
        return repo.findById(id).orElseThrow(() -> new BookingNotFoundException(id));
    }

    /**
     * One booking, if the caller made it or is an administrator. Someone else's booking is reported
     * as not found (404), so its existence is not revealed.
     */
    @Transactional(readOnly = true)
    public Booking get(Long id, Caller caller) {
        return checkVisible(get(id), caller);
    }

    /** The bookings made by the signed-in account, newest first. */
    @Transactional(readOnly = true)
    public Page<Booking> listMine(Caller caller, int page, int size) {
        return repo.findByOwnerId(caller.subject(), PageRequest.of(page, size, NEWEST_FIRST));
    }

    private Booking lockVisible(Long id, Caller caller) {
        Booking booking = repo.findByIdForUpdate(id).orElseThrow(() -> new BookingNotFoundException(id));
        return checkVisible(booking, caller);
    }

    /** A null caller is an internal call (tests, jobs): no ownership check. */
    private static Booking checkVisible(Booking booking, Caller caller) {
        if (caller != null && !caller.admin() && !booking.isOwnedBy(caller.subject())) {
            throw new BookingNotFoundException(booking.getId());
        }
        return booking;
    }

    @Transactional(readOnly = true)
    public Page<Booking> listByCustomer(Long customerId, int page, int size) {
        return repo.findByCustomerId(customerId, PageRequest.of(page, size, NEWEST_FIRST));
    }

    @Transactional(readOnly = true)
    public Page<Booking> listByEvent(Long eventId, int page, int size) {
        return repo.findByEventId(eventId, PageRequest.of(page, size, NEWEST_FIRST));
    }

    /** Seats held by PENDING and CONFIRMED bookings (EXPIRED and CANCELLED gave theirs back). */
    @Transactional(readOnly = true)
    public long countBookedSeats(Long eventId) {
        return repo.sumSeats(eventId, HOLDING_SEATS);
    }

    /**
     * Looks up the event title via OpenFeign. Returns null if event-service
     * is unreachable (graceful degradation — TP5).
     */
    public String getEventTitle(Long eventId) {
        Optional<EventResponse> found = eventClient.findEvent(eventId);
        return found == null ? null : found.map(EventResponse::title).orElse(null);
    }
}
