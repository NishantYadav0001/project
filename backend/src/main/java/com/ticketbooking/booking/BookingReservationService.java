package com.ticketbooking.booking;

import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.IdempotencyService;
import com.ticketbooking.common.LockStrategyType;
import com.ticketbooking.inventory.SeatLockStrategyFactory;
import org.springframework.stereotype.Service;

@Service
public class BookingReservationService {

    private static final String ENDPOINT = "POST:/api/bookings/reserve";

    private final SeatLockStrategyFactory strategyFactory;
    private final IdempotencyService idempotencyService;

    public BookingReservationService(
            SeatLockStrategyFactory strategyFactory,
            IdempotencyService idempotencyService
    ) {
        this.strategyFactory = strategyFactory;
        this.idempotencyService = idempotencyService;
    }

    public IdempotencyResult<BookingReservationResponse> reserve(
            ReserveBookingRequest request,
            String idempotencyKey,
            LockStrategyType strategyType
    ) {
        ReserveBookingRequest normalizedRequest = request.normalized();
        var existing = idempotencyService.find(
                idempotencyKey,
                ENDPOINT,
                normalizedRequest,
                BookingReservationResponse.class
        );
        if (existing.isPresent()) {
            return existing.get();
        }
        return strategyFactory.getStrategy(strategyType).reserve(
                normalizedRequest,
                idempotencyKey
        );
    }
}
