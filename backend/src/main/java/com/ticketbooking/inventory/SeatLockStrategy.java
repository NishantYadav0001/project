package com.ticketbooking.inventory;

import com.ticketbooking.booking.BookingReservationResponse;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.LockStrategyType;

public interface SeatLockStrategy {

    LockStrategyType getStrategyType();

    IdempotencyResult<BookingReservationResponse> reserve(
            ReserveBookingRequest request,
            String idempotencyKey
    );
}
