package com.ticketflow.bookingservice.entities;

import com.ticketflow.bookingservice.exceptions.InvalidBookingStateException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "bookings")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long eventId;

    @Column(nullable = false)
    private Long customerId;

    @Column(nullable = false)
    private int seats;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BookingStatus status = BookingStatus.PENDING;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /** End of the temporary hold. Only meaningful while the booking is PENDING. */
    private Instant expiresAt;

    /** Client-supplied key that makes creation idempotent (null when the client sent none). */
    @Column(length = 100, updatable = false)
    private String idempotencyKey;

    /** Keycloak user id ("sub") of the account that made the booking; null for older bookings. */
    @Column(length = 64, updatable = false)
    private String ownerId;

    protected Booking() {
        // required by JPA
    }

    public Booking(Long eventId, Long customerId, int seats) {
        this(eventId, customerId, seats, null, null);
    }

    /** A temporary hold: PENDING until {@code expiresAt}. */
    public Booking(Long eventId, Long customerId, int seats, Instant expiresAt, String idempotencyKey) {
        this(eventId, customerId, seats, expiresAt, idempotencyKey, null);
    }

    /** A temporary hold made by the account {@code ownerId}. */
    public Booking(Long eventId, Long customerId, int seats, Instant expiresAt, String idempotencyKey,
                   String ownerId) {
        this.ownerId = ownerId;
        this.eventId = eventId;
        this.customerId = customerId;
        this.seats = seats;
        this.expiresAt = expiresAt;
        this.idempotencyKey = idempotencyKey;
    }

    /** True when this PENDING hold has run out at {@code now}. */
    public boolean isHoldExpired(Instant now) {
        return status == BookingStatus.PENDING && expiresAt != null && !now.isBefore(expiresAt);
    }

    /** True when a replay of the same Idempotency-Key carries the same request. */
    public boolean sameRequestAs(Long eventId, Long customerId, int seats) {
        return this.eventId.equals(eventId) && this.customerId.equals(customerId) && this.seats == seats;
    }

    public boolean isOwnedBy(String subject) {
        return ownerId != null && ownerId.equals(subject);
    }

    public void confirm() {
        requireStatus(BookingStatus.PENDING, "confirm");
        this.status = BookingStatus.CONFIRMED;
        this.expiresAt = null; // a confirmed booking never expires
    }

    public void cancel() {
        if (!status.holdsSeats()) {
            throw new InvalidBookingStateException(id, status, "cancel");
        }
        this.status = BookingStatus.CANCELLED;
    }

    public void expire() {
        requireStatus(BookingStatus.PENDING, "expire");
        this.status = BookingStatus.EXPIRED;
    }

    private void requireStatus(BookingStatus expected, String action) {
        if (status != expected) {
            throw new InvalidBookingStateException(id, status, action);
        }
    }

    public Long getId() { return id; }
    public Long getEventId() { return eventId; }
    public Long getCustomerId() { return customerId; }
    public int getSeats() { return seats; }
    public BookingStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getOwnerId() { return ownerId; }
}
