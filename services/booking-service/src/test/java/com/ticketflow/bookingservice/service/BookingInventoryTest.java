package com.ticketflow.bookingservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.ticketflow.bookingservice.PostgresTestcontainersConfiguration;
import com.ticketflow.bookingservice.client.EventClient;
import com.ticketflow.bookingservice.dto.BookingRequest;
import com.ticketflow.bookingservice.dto.EventResponse;
import com.ticketflow.bookingservice.entities.Booking;
import com.ticketflow.bookingservice.entities.BookingStatus;
import com.ticketflow.bookingservice.exceptions.NotEnoughSeatsException;
import com.ticketflow.bookingservice.repos.BookingRepo;
import com.ticketflow.bookingservice.repos.EventInventoryRepo;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Atomic inventory, temporary holds and idempotency against a real PostgreSQL, with real
 * concurrent requests. The expiry job is switched off so each test decides when holds expire.
 */
@Import(PostgresTestcontainersConfiguration.class)
@SpringBootTest(properties = {"eureka.client.enabled=false",
        "spring.cloud.openfeign.circuitbreaker.enabled=false",
        "booking.hold.expiry-job.enabled=false"})
class BookingInventoryTest {

    private static final long EVENT_ID = 42L;
    private static final int CAPACITY = 5;

    @Autowired
    BookingService service;

    @Autowired
    BookingRepo bookings;

    @Autowired
    EventInventoryRepo inventory;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EventClient eventClient;

    @BeforeEach
    void freshEvent() {
        bookings.deleteAll();
        inventory.deleteAll();
        when(eventClient.findEvent(anyLong())).thenReturn(Optional.of(new EventResponse(EVENT_ID, "Concert", "Casablanca",
                Instant.now().plus(30, ChronoUnit.DAYS), new BigDecimal("150.00"), CAPACITY, "PUBLISHED")));
    }

    @Test
    void twentyCustomersRacingForFiveSeatsNeverOversell() throws Exception {
        List<Callable<Booking>> attempts = new ArrayList<>();
        for (long customer = 1; customer <= 20; customer++) {
            long c = customer;
            attempts.add(() -> service.create(new BookingRequest(EVENT_ID, c, 1)));
        }

        List<Object> results = runAllAtOnce(attempts);

        long booked = results.stream().filter(Booking.class::isInstance).count();
        long refused = results.stream().filter(NotEnoughSeatsException.class::isInstance).count();
        assertThat(booked).isEqualTo(CAPACITY);
        assertThat(refused).isEqualTo(20 - CAPACITY);
        assertThat(inventory.findById(EVENT_ID).orElseThrow().getReservedSeats()).isEqualTo(CAPACITY);
        assertThat(inventory.findById(EVENT_ID).orElseThrow().getAvailableSeats()).isZero();
        assertThat(service.countBookedSeats(EVENT_ID)).isEqualTo(CAPACITY);
    }

    @Test
    void theSameRequestSentTenTimesAtOnceCreatesOneBooking() throws Exception {
        List<Callable<Booking>> copies = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            copies.add(() -> service.create(new BookingRequest(EVENT_ID, 7L, 2), "same-key"));
        }

        List<Object> results = runAllAtOnce(copies);

        Set<Long> ids = results.stream().map(r -> ((Booking) r).getId()).collect(Collectors.toSet());
        assertThat(ids).hasSize(1);
        assertThat(bookings.count()).isEqualTo(1);
        assertThat(inventory.findById(EVENT_ID).orElseThrow().getReservedSeats()).isEqualTo(2);
    }

    @Test
    void anExpiredHoldGivesItsSeatsBack() {
        Booking hold = service.create(new BookingRequest(EVENT_ID, 7L, CAPACITY));
        assertThat(hold.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(hold.getExpiresAt()).isAfter(Instant.now());

        // Pretend the hold duration has passed.
        jdbc.update("UPDATE bookings SET expires_at = now() - interval '1 second' WHERE id = ?", hold.getId());
        assertThat(service.expireOverdueHolds(100)).isEqualTo(1);

        assertThat(bookings.findById(hold.getId()).orElseThrow().getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(inventory.findById(EVENT_ID).orElseThrow().getReservedSeats()).isZero();
        // The seats can be booked again.
        assertThat(service.create(new BookingRequest(EVENT_ID, 8L, CAPACITY)).getStatus())
                .isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void aConfirmedBookingIsNeverExpired() {
        Booking booking = service.create(new BookingRequest(EVENT_ID, 7L, 2));
        service.confirm(booking.getId());

        jdbc.update("UPDATE bookings SET expires_at = now() - interval '1 second' WHERE id = ?", booking.getId());
        assertThat(service.expireOverdueHolds(100)).isZero();
        assertThat(inventory.findById(EVENT_ID).orElseThrow().getReservedSeats()).isEqualTo(2);
    }

    /** Starts every task at the same instant; returns each result or the exception it threw. */
    private static List<Object> runAllAtOnce(List<Callable<Booking>> tasks) throws InterruptedException {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Booking>> futures = new ArrayList<>();
            for (Callable<Booking> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Booking> f : futures) {
                try {
                    results.add(f.get());
                } catch (ExecutionException e) {
                    results.add(e.getCause());
                }
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
