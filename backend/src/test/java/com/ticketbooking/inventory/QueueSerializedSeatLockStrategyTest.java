package com.ticketbooking.inventory;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ticketbooking.booking.BookingReservationResponse;
import com.ticketbooking.booking.BookingReservationTransaction;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.LockStrategyType;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class QueueSerializedSeatLockStrategyTest {

    @Test
    @SuppressWarnings("unchecked")
    void queueSerializedStrategySerializesRequestsPerShowInLocalMode() throws Exception {
        BookingReservationTransaction transaction = mock(BookingReservationTransaction.class);
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maxActive = new AtomicInteger();
        when(transaction.reserve(
                any(ReserveBookingRequest.class),
                anyString(),
                eq(LockAcquisitionMode.CONSTRAINT)
        )).thenAnswer(invocation -> {
            int current = active.incrementAndGet();
            maxActive.accumulateAndGet(current, Math::max);
            Thread.sleep(15);
            active.decrementAndGet();
            return new IdempotencyResult<>(201, mock(BookingReservationResponse.class));
        });

        QueueSerializedCoordinator coordinator = new QueueSerializedCoordinator(
                mock(KafkaTemplate.class),
                mock(RedissonClient.class),
                new ObjectMapper(),
                transaction,
                false,
                "seat-allocations",
                64,
                Duration.ofSeconds(5),
                Duration.ofSeconds(10)
        );
        QueueSerializedSeatLockStrategy strategy = new QueueSerializedSeatLockStrategy(coordinator);

        ExecutorService pool = Executors.newFixedThreadPool(12);
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<?>> futures = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger keys = new AtomicInteger();
        for (int i = 0; i < 12; i++) {
            futures.add(pool.submit(() -> {
                gate.await();
                return strategy.reserve(
                        new ReserveBookingRequest(1L, List.of(5L), "buyer"),
                        "s6-key-" + keys.incrementAndGet()
                );
            }));
        }
        gate.countDown();
        for (Future<?> future : futures) {
            future.get();
        }
        pool.shutdown();

        assertEquals(1, maxActive.get());
        assertEquals(LockStrategyType.QUEUE_SERIALIZED, strategy.getStrategyType());
    }
}
