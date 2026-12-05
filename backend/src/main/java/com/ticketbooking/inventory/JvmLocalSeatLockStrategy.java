package com.ticketbooking.inventory;

import com.ticketbooking.booking.BookingReservationResponse;
import com.ticketbooking.booking.BookingReservationTransaction;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.LockStrategyType;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;

@Component
public class JvmLocalSeatLockStrategy implements SeatLockStrategy {

    private final BookingReservationTransaction reservationTransaction;
    private final ConcurrentMap<String, ReentrantLock> seatLocks = new ConcurrentHashMap<>();

    public JvmLocalSeatLockStrategy(BookingReservationTransaction reservationTransaction) {
        this.reservationTransaction = reservationTransaction;
    }

    @Override
    public LockStrategyType getStrategyType() {
        return LockStrategyType.JVM_LOCAL;
    }

    @Override
    public IdempotencyResult<BookingReservationResponse> reserve(
            ReserveBookingRequest request,
            String idempotencyKey
    ) {
        ReserveBookingRequest normalized = request.normalized();
        List<ReentrantLock> acquired = new ArrayList<>();
        try {
            for (Long seatId : normalized.sortedSeatIds()) {
                ReentrantLock lock = seatLocks.computeIfAbsent(
                        normalized.showId() + ":" + seatId,
                        ignored -> new ReentrantLock()
                );
                lock.lock();
                acquired.add(lock);
            }
            return reservationTransaction.reserve(
                    normalized,
                    idempotencyKey,
                    LockAcquisitionMode.JVM_LOCAL
            );
        } finally {
            for (int i = acquired.size() - 1; i >= 0; i--) {
                acquired.get(i).unlock();
            }
        }
    }
}
