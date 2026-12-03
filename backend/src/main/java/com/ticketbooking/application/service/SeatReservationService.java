package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.LockRequest;
import com.ticketbooking.api.dto.LockResponse;
import com.ticketbooking.domain.model.LockAcquisitionMode;
import com.ticketbooking.domain.model.LockStrategyType;

public interface SeatReservationService {

    LockResponse reserveSeats(
            LockRequest request,
            LockAcquisitionMode acquisitionMode,
            LockStrategyType strategyType
    );
}
