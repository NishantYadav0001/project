package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.LockRequest;
import com.ticketbooking.api.dto.LockResponse;
import com.ticketbooking.common.LockStrategyType;
import com.ticketbooking.inventory.LockAcquisitionMode;

public interface SeatReservationService {

    LockResponse reserveSeats(
            LockRequest request,
            LockAcquisitionMode acquisitionMode,
            LockStrategyType strategyType
    );
}
