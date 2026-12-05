package com.ticketbooking.inventory;

import com.ticketbooking.booking.BookingReservationResponse;

public record QueueAllocationReply(
        String correlationId,
        int responseStatus,
        BookingReservationResponse responseBody,
        String errorType,
        String errorMessage
) {
}
