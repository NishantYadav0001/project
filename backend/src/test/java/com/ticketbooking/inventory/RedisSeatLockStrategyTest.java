package com.ticketbooking.inventory;

import com.ticketbooking.booking.BookingReservationResponse;
import com.ticketbooking.booking.BookingReservationTransaction;
import com.ticketbooking.booking.BookingStatus;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.LockStrategyType;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisSeatLockStrategyTest {

    @Test
    void acquiresLocksInAscendingSeatIdOrderBeforeStartingDatabaseTransaction()
            throws InterruptedException {
        RedissonClient redissonClient = mock(RedissonClient.class);
        BookingReservationTransaction transaction = mock(BookingReservationTransaction.class);
        RLock seatOneLock = mock(RLock.class);
        RLock seatTwoLock = mock(RLock.class);
        RLock seatThreeLock = mock(RLock.class);
        when(redissonClient.getLock("ticket-booking:show:9:seat:1")).thenReturn(seatOneLock);
        when(redissonClient.getLock("ticket-booking:show:9:seat:2")).thenReturn(seatTwoLock);
        when(redissonClient.getLock("ticket-booking:show:9:seat:3")).thenReturn(seatThreeLock);
        when(seatOneLock.tryLock(100, 500, TimeUnit.MILLISECONDS)).thenReturn(true);
        when(seatTwoLock.tryLock(100, 500, TimeUnit.MILLISECONDS)).thenReturn(true);
        when(seatThreeLock.tryLock(100, 500, TimeUnit.MILLISECONDS)).thenReturn(true);

        ReserveBookingRequest request = new ReserveBookingRequest(9L, List.of(3L, 1L, 2L), "buyer");
        BookingReservationResponse response = new BookingReservationResponse(
                14L,
                9L,
                "buyer",
                BookingStatus.PENDING,
                List.of(1L, 2L, 3L),
                UUID.randomUUID(),
                Instant.now().plusSeconds(300)
        );
        IdempotencyResult<BookingReservationResponse> result = new IdempotencyResult<>(201, response);
        when(transaction.reserve(
                org.mockito.ArgumentMatchers.any(ReserveBookingRequest.class),
                org.mockito.ArgumentMatchers.eq("reserve-key"),
                org.mockito.ArgumentMatchers.eq(LockAcquisitionMode.OPTIMISTIC)
        )).thenReturn(result);

        RedisSeatLockStrategy strategy = new RedisSeatLockStrategy(
                redissonClient,
                transaction,
                Duration.ofMillis(100),
                Duration.ofMillis(500)
        );
        IdempotencyResult<BookingReservationResponse> actual =
                strategy.reserve(request, "reserve-key");

        assertSame(result, actual);
        assertEquals(LockStrategyType.REDIS, strategy.getStrategyType());
        var order = inOrder(redissonClient, seatOneLock, seatTwoLock, seatThreeLock, transaction);
        order.verify(redissonClient).getLock("ticket-booking:show:9:seat:1");
        order.verify(seatOneLock).tryLock(100, 500, TimeUnit.MILLISECONDS);
        order.verify(redissonClient).getLock("ticket-booking:show:9:seat:2");
        order.verify(seatTwoLock).tryLock(100, 500, TimeUnit.MILLISECONDS);
        order.verify(redissonClient).getLock("ticket-booking:show:9:seat:3");
        order.verify(seatThreeLock).tryLock(100, 500, TimeUnit.MILLISECONDS);
        order.verify(transaction).reserve(
                org.mockito.ArgumentMatchers.any(ReserveBookingRequest.class),
                org.mockito.ArgumentMatchers.eq("reserve-key"),
                org.mockito.ArgumentMatchers.eq(LockAcquisitionMode.OPTIMISTIC)
        );
    }
}
