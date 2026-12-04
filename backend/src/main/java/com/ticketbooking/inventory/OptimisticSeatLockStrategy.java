package com.ticketbooking.inventory;

import com.ticketbooking.booking.BookingReservationResponse;
import com.ticketbooking.booking.BookingReservationTransaction;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.LockStrategyType;
import org.springframework.stereotype.Component;

@Component
public class OptimisticSeatLockStrategy implements SeatLockStrategy {

    private final BookingReservationTransaction reservationTransaction;

    public OptimisticSeatLockStrategy(BookingReservationTransaction reservationTransaction) {
        this.reservationTransaction = reservationTransaction;
    }

    @Override
    public LockStrategyType getStrategyType() {
        return LockStrategyType.OPTIMISTIC;
    }

    @Override
    public IdempotencyResult<BookingReservationResponse> reserve(
            ReserveBookingRequest request,
            String idempotencyKey
    ) {
        return reservationTransaction.reserve(
                request,
                idempotencyKey,
                LockAcquisitionMode.OPTIMISTIC
        );
    }
}
