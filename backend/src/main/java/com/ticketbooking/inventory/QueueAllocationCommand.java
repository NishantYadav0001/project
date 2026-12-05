package com.ticketbooking.inventory;

import java.util.List;

public record QueueAllocationCommand(
        String correlationId,
        String replyChannel,
        Long showId,
        List<Long> seatIds,
        String userId,
        String idempotencyKey
) {
}
