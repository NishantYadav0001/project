package com.ticketbooking.api.dto;

import com.ticketbooking.booking.BookingStatus;

import java.time.Instant;
import java.util.List;

public record BookingConfirmationResponse(
        Long bookingId,
        BookingStatus status,
        List<Long> seatIds,
        Instant confirmedAt
) {
}
