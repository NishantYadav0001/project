package com.ticketbooking.booking;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record BookingReservationResponse(
        Long bookingId,
        Long showId,
        String userId,
        BookingStatus status,
        List<Long> seatIds,
        UUID lockToken,
        Instant expiresAt
) {
}
