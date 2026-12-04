package com.ticketbooking.event;

import java.time.Instant;

public record EventShowView(
        Long id,
        Instant startTime,
        String screenName
) {
}
