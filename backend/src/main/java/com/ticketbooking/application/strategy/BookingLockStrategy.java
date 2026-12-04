package com.ticketbooking.application.strategy;

import com.ticketbooking.api.dto.LockRequest;
import com.ticketbooking.api.dto.LockResponse;
import com.ticketbooking.common.LockStrategyType;

public interface BookingLockStrategy {

    LockStrategyType getStrategyType();

    LockResponse acquireLock(LockRequest request);
}
