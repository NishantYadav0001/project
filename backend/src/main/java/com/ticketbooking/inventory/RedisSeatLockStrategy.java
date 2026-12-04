package com.ticketbooking.inventory;

import com.ticketbooking.booking.BookingReservationResponse;
import com.ticketbooking.booking.BookingReservationTransaction;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.LockStrategyType;
import com.ticketbooking.domain.exception.LockAcquisitionInterruptedException;
import com.ticketbooking.domain.exception.SeatAlreadyLockedException;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class RedisSeatLockStrategy implements SeatLockStrategy {

    private final RedissonClient redissonClient;
    private final BookingReservationTransaction reservationTransaction;
    private final Duration waitTime;
    private final Duration leaseTime;

    public RedisSeatLockStrategy(
            RedissonClient redissonClient,
            BookingReservationTransaction reservationTransaction,
            @Value("${app.locking.wait-time:PT2S}") Duration waitTime,
            @Value("${app.locking.redis-lease:PT10S}") Duration leaseTime
    ) {
        this.redissonClient = redissonClient;
        this.reservationTransaction = reservationTransaction;
        this.waitTime = waitTime;
        this.leaseTime = leaseTime;
    }

    @Override
    public LockStrategyType getStrategyType() {
        return LockStrategyType.REDIS;
    }

    @Override
    public IdempotencyResult<BookingReservationResponse> reserve(
            ReserveBookingRequest request,
            String idempotencyKey
    ) {
        List<Long> sortedSeatIds = request.sortedSeatIds();
        List<RLock> acquiredLocks = new ArrayList<>();
        try {
            for (Long seatId : sortedSeatIds) {
                RLock lock = redissonClient.getLock(
                        "ticket-booking:show:" + request.showId() + ":seat:" + seatId
                );
                boolean acquired = lock.tryLock(
                        waitTime.toMillis(),
                        leaseTime.toMillis(),
                        TimeUnit.MILLISECONDS
                );
                if (!acquired) {
                    throw new SeatAlreadyLockedException(
                            "Seat " + seatId + " is currently being reserved."
                    );
                }
                acquiredLocks.add(lock);
            }

            return reservationTransaction.reserve(
                    request.normalized(),
                    idempotencyKey,
                    LockAcquisitionMode.OPTIMISTIC
            );
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new LockAcquisitionInterruptedException(
                    "Interrupted while acquiring Redis seat locks.", exception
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
