package com.ticketbooking.inventory;

import com.ticketbooking.booking.BookingReservationResponse;
import com.ticketbooking.booking.BookingReservationTransaction;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.LockStrategyType;
import com.ticketbooking.domain.exception.SeatAlreadyLockedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

@Component
public class ConstraintFirstSeatLockStrategy implements SeatLockStrategy {

    private final BookingReservationTransaction reservationTransaction;

    public ConstraintFirstSeatLockStrategy(BookingReservationTransaction reservationTransaction) {
        this.reservationTransaction = reservationTransaction;
    }

    @Override
    public LockStrategyType getStrategyType() {
        return LockStrategyType.CONSTRAINT;
    }

    @Override
    public IdempotencyResult<BookingReservationResponse> reserve(
            ReserveBookingRequest request,
            String idempotencyKey
    ) {
        try {
            return reservationTransaction.reserve(
                    request.normalized(),
                    idempotencyKey,
                    LockAcquisitionMode.CONSTRAINT
            );
        } catch (DataIntegrityViolationException exception) {
            throw new SeatAlreadyLockedException(
                    "One or more requested seats are already claimed.",
                    exception
            );
        }
    }
}
