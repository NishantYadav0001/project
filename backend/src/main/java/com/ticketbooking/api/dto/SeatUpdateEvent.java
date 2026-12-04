package com.ticketbooking.api.dto;

import java.time.Instant;
import java.util.List;

public record SeatUpdateEvent(
        Long eventId,
        String action,
        List<Long> seatIds,
        Instant occurredAt
) {
}
