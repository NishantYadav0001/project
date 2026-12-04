package com.ticketbooking.api.dto;

import com.ticketbooking.common.LockStrategyType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record LockResponse(
        Long bookingId,
        UUID lockToken,
        Instant lockExpiresAt,
        List<Long> seatIds,
        LockStrategyType strategy
) {
}
