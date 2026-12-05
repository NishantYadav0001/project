package com.ticketbooking.inventory;

import com.ticketbooking.booking.BookingReservationTransaction;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.common.LockStrategyType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class MissingSeatLockStrategiesTest {

    @Test
    void fiftyJvmLocalRequestsAllowOnlyOneActiveTransactionForOneSeat()
            throws Exception {
        BookingReservationTransaction transaction = mock(BookingReservationTransaction.class);
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maximumActive = new AtomicInteger();
        org.mockito.Mockito.when(transaction.reserve(
                org.mockito.ArgumentMatchers.any(ReserveBookingRequest.class),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq(LockAcquisitionMode.JVM_LOCAL)
        )).thenAnswer(invocation -> {
            int now = active.incrementAndGet();
            maximumActive.accumulateAndGet(now, Math::max);
            Thread.sleep(20);
            active.decrementAndGet();
            return null;
        });

        JvmLocalSeatLockStrategy strategy = new JvmLocalSeatLockStrategy(transaction);
        ReserveBookingRequest request = new ReserveBookingRequest(
                1L,
                List.of(7L),
                "buyer"
        );
        ExecutorService pool = Executors.newFixedThreadPool(50);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger keyCounter = new AtomicInteger();
        for (int i = 0; i < 50; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                strategy.reserve(request, "key-" + keyCounter.incrementAndGet());
                return null;
            }));
        }
        start.countDown();
        for (Future<?> future : futures) {
            future.get();
        }
        pool.shutdown();

        assertEquals(1, maximumActive.get());
        assertEquals(LockStrategyType.JVM_LOCAL, strategy.getStrategyType());
    }

    @Test
    void naiveAndConstraintStrategiesUseTheirDistinctAcquisitionModes() {
        BookingReservationTransaction transaction = mock(BookingReservationTransaction.class);
        ReserveBookingRequest request = new ReserveBookingRequest(
                1L,
                List.of(7L),
                "buyer"
        );

        NaiveSeatLockStrategy naive = new NaiveSeatLockStrategy(transaction);
        naive.reserve(request, "naive-key");

        ConstraintFirstSeatLockStrategy constraint =
                new ConstraintFirstSeatLockStrategy(transaction);
        constraint.reserve(request, "constraint-key");

        org.mockito.Mockito.verify(transaction).reserve(
                org.mockito.ArgumentMatchers.any(ReserveBookingRequest.class),
                org.mockito.ArgumentMatchers.eq("naive-key"),
                org.mockito.ArgumentMatchers.eq(LockAcquisitionMode.NAIVE)
        );
        org.mockito.Mockito.verify(transaction).reserve(
                org.mockito.ArgumentMatchers.any(ReserveBookingRequest.class),
                org.mockito.ArgumentMatchers.eq("constraint-key"),
                org.mockito.ArgumentMatchers.eq(LockAcquisitionMode.CONSTRAINT)
        );
    }
}
