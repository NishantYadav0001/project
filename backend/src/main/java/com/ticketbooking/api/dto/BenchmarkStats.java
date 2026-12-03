package com.ticketbooking.api.dto;

public record BenchmarkStats(
        long available,
        long locked,
        long booked,
        long total
) {
}
