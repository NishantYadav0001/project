package com.ticketbooking.infrastructure.scheduling;

import com.ticketbooking.application.service.BookingExpiryService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class LockExpiryScheduler {

    private final BookingExpiryService bookingExpiryService;

    public LockExpiryScheduler(BookingExpiryService bookingExpiryService) {
        this.bookingExpiryService = bookingExpiryService;
    }

    @Scheduled(fixedDelayString = "${app.booking.sweeper-interval-ms:30000}")
    public void expireStaleLocks() {
        bookingExpiryService.expireExpiredBookings();
    }
}
