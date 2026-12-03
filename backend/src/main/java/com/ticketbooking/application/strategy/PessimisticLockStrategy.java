package com.ticketbooking.application.strategy;

import com.ticketbooking.api.dto.LockRequest;
import com.ticketbooking.api.dto.LockResponse;
import com.ticketbooking.application.service.SeatReservationService;
import com.ticketbooking.domain.exception.InvalidBookingRequestException;
import com.ticketbooking.domain.model.LockAcquisitionMode;
import com.ticketbooking.domain.model.LockStrategyType;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

@Component
public class PessimisticLockStrategy implements BookingLockStrategy {

    private final SeatReservationService seatReservationService;

    public PessimisticLockStrategy(SeatReservationService seatReservationService) {
        this.seatReservationService = seatReservationService;
    }

    @Override
    public LockStrategyType getStrategyType() {
        return LockStrategyType.PESSIMISTIC;
    }

    @Override
    public LockResponse acquireLock(LockRequest request) {
        if (request == null) {
            throw new InvalidBookingRequestException("A lock request is required.");
        }
        List<Long> sortedSeatIds = request.sortedSeatIds();
        Collections.sort(sortedSeatIds);
        return seatReservationService.reserveSeats(
                new LockRequest(request.eventId(), sortedSeatIds),
                LockAcquisitionMode.PESSIMISTIC,
                getStrategyType()
        );
    }
}
