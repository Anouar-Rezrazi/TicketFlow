package com.ticketflow.bookingservice.scheduling;

import com.ticketflow.bookingservice.service.BookingService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Releases the seats of temporary holds that were never confirmed.
 * Runs every {@code booking.hold.sweep-interval}; each run handles batches until nothing is overdue.
 * Safe with several instances of booking-service (the query uses FOR UPDATE SKIP LOCKED).
 */
@Component
@ConditionalOnProperty(name = "booking.hold.expiry-job.enabled", havingValue = "true", matchIfMissing = true)
public class BookingExpiryJob {

    private final BookingService service;
    private final int batchSize;

    public BookingExpiryJob(BookingService service, @Value("${booking.hold.expiry-batch-size:100}") int batchSize) {
        this.service = service;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${booking.hold.sweep-interval:PT30S}",
            initialDelayString = "${booking.hold.sweep-interval:PT30S}")
    public void expireOverdueHolds() {
        // One transaction per batch keeps locks short.
        while (service.expireOverdueHolds(batchSize) == batchSize) {
            // a full batch means there may be more
        }
    }
}
