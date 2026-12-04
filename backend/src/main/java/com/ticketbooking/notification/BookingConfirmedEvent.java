package com.ticketbooking.notification;

import java.time.Instant;
import java.util.List;

public record BookingConfirmedEvent(
        Long bookingId,
        Long eventId,
        List<Long> seatIds,
        Instant confirmedAt
) {
}
