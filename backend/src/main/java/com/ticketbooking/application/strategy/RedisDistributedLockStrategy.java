package com.ticketbooking.application.strategy;

import com.ticketbooking.api.dto.LockRequest;
import com.ticketbooking.api.dto.LockResponse;
import com.ticketbooking.application.service.SeatReservationService;
import com.ticketbooking.domain.exception.InvalidBookingRequestException;
import com.ticketbooking.domain.exception.LockAcquisitionInterruptedException;
import com.ticketbooking.domain.exception.SeatAlreadyLockedException;
import com.ticketbooking.domain.model.LockAcquisitionMode;
import com.ticketbooking.domain.model.LockStrategyType;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class RedisDistributedLockStrategy implements BookingLockStrategy {

    private final RedissonClient redissonClient;
    private final SeatReservationService seatReservationService;
    private final Duration holdDuration;

    public RedisDistributedLockStrategy(
            RedissonClient redissonClient,
            SeatReservationService seatReservationService,
            @Value("${app.booking.hold-duration:PT5M}") Duration holdDuration
    ) {
        this.redissonClient = redissonClient;
        this.seatReservationService = seatReservationService;
        this.holdDuration = holdDuration;
    }

    @Override
    public LockStrategyType getStrategyType() {
        return LockStrategyType.REDIS;
    }

    @Override
    public LockResponse acquireLock(LockRequest request) {
        if (request == null) {
            throw new InvalidBookingRequestException("A lock request is required.");
        }
        List<Long> sortedSeatIds = request.sortedSeatIds();
        Collections.sort(sortedSeatIds);
        List<RLock> acquiredLocks = new ArrayList<>();

        try {
            for (Long seatId : sortedSeatIds) {
                RLock lock = redissonClient.getLock(
                        "ticket-booking:event:" + request.eventId() + ":seat:" + seatId
                );
                boolean acquired = lock.tryLock(0, holdDuration.toMillis(), TimeUnit.MILLISECONDS);
                if (!acquired) {
                    throw new SeatAlreadyLockedException("Seat " + seatId + " is already locked.");
                }
                acquiredLocks.add(lock);
            }

            return seatReservationService.reserveSeats(
                    new LockRequest(request.eventId(), sortedSeatIds),
                    LockAcquisitionMode.OPTIMISTIC,
                    getStrategyType()
            );
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new LockAcquisitionInterruptedException(
                    "Interrupted while acquiring distributed seat locks.", exception
            );
        } finally {
            for (int index = acquiredLocks.size() - 1; index >= 0; index--) {
                RLock lock = acquiredLocks.get(index);
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            }
        }
    }
}
