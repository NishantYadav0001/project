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
public class RedisNoBackstopSeatLockStrategy implements SeatLockStrategy {

    private final RedissonClient redissonClient;
    private final BookingReservationTransaction reservationTransaction;
    private final Duration waitTime;
    private final Duration leaseTime;

    public RedisNoBackstopSeatLockStrategy(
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
        return LockStrategyType.REDIS_NO_BACKSTOP;
    }

    @Override
    public IdempotencyResult<BookingReservationResponse> reserve(
            ReserveBookingRequest request,
            String idempotencyKey
    ) {
        ReserveBookingRequest normalized = request.normalized();
        List<RLock> acquired = new ArrayList<>();
        try {
            for (Long seatId : normalized.sortedSeatIds()) {
                RLock lock = redissonClient.getLock(
                        "ticket-booking:show:" + normalized.showId() + ":seat:" + seatId
                );
                if (!lock.tryLock(
                        waitTime.toMillis(),
                        leaseTime.toMillis(),
                        TimeUnit.MILLISECONDS
                )) {
                    throw new SeatAlreadyLockedException(
                            "Seat " + seatId + " is currently being reserved."
                    );
                }
                acquired.add(lock);
            }
            return reservationTransaction.reserve(
                    normalized,
                    idempotencyKey,
                    LockAcquisitionMode.NONE
            );
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new LockAcquisitionInterruptedException(
                    "Interrupted while acquiring Redis seat locks.",
                    exception
            );
        } finally {
            for (int i = acquired.size() - 1; i >= 0; i--) {
                RLock lock = acquired.get(i);
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            }
        }
    }
}
