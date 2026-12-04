package com.ticketbooking.notification;

import java.time.Instant;
import java.util.List;

public record SeatStateChangedEvent(
        Long eventId,
        String action,
        List<Long> seatIds,
        Instant occurredAt
) {
}
