package com.ticketbooking.common;

public record IdempotencyResult<T>(
        int responseStatus,
        T responseBody
) {
}
