package com.ticketbooking.inventory;

import com.ticketbooking.booking.BookingReservationResponse;
import com.ticketbooking.booking.BookingReservationTransaction;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.LockStrategyType;
import org.springframework.stereotype.Component;

@Component
public class PessimisticSeatLockStrategy implements SeatLockStrategy {

    private final BookingReservationTransaction reservationTransaction;

    public PessimisticSeatLockStrategy(BookingReservationTransaction reservationTransaction) {
        this.reservationTransaction = reservationTransaction;
    }

    @Override
    public LockStrategyType getStrategyType() {
        return LockStrategyType.PESSIMISTIC;
    }

    @Override
    public IdempotencyResult<BookingReservationResponse> reserve(
            ReserveBookingRequest request,
            String idempotencyKey
    ) {
        return reservationTransaction.reserve(
                request,
                idempotencyKey,
                LockAcquisitionMode.PESSIMISTIC
        );
    }
}
