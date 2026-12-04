package com.ticketbooking.booking;

import java.time.Instant;
import java.util.List;

public record BookingOperationResponse(
        Long bookingId,
        BookingStatus status,
        List<Long> seatIds,
        String paymentReference,
        Instant updatedAt,
        String message
) {

    public boolean requiresRefund() {
        return status == BookingStatus.REFUND_REQUIRED;
    }
}
