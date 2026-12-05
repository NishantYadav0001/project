package com.ticketbooking.inventory;

import com.ticketbooking.booking.BookingReservationResponse;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.LockStrategyType;
import org.springframework.stereotype.Component;

@Component
public class QueueSerializedSeatLockStrategy implements SeatLockStrategy {

    private final QueueSerializedCoordinator coordinator;

    public QueueSerializedSeatLockStrategy(QueueSerializedCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    @Override
    public LockStrategyType getStrategyType() {
        return LockStrategyType.QUEUE_SERIALIZED;
    }

    @Override
    public IdempotencyResult<BookingReservationResponse> reserve(
            ReserveBookingRequest request,
            String idempotencyKey
    ) {
        return coordinator.submit(request.normalized(), idempotencyKey);
    }
}
