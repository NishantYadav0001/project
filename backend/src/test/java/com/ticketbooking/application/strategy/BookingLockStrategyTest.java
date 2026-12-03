package com.ticketbooking.application.strategy;

import com.ticketbooking.api.dto.LockRequest;
import com.ticketbooking.api.dto.LockResponse;
import com.ticketbooking.application.service.SeatReservationService;
import com.ticketbooking.domain.model.LockAcquisitionMode;
import com.ticketbooking.domain.model.LockStrategyType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingLockStrategyTest {

    @Mock
    private SeatReservationService seatReservationService;

    @Test
    void databaseStrategiesSortSeatIdsBeforeReservation() {
        LockRequest request = new LockRequest(1L, List.of(9L, 2L, 5L));

        new OptimisticLockStrategy(seatReservationService).acquireLock(request);
        verifySortedReservation(LockAcquisitionMode.OPTIMISTIC, LockStrategyType.OPTIMISTIC);

        reset(seatReservationService);
        new PessimisticLockStrategy(seatReservationService).acquireLock(request);
        verifySortedReservation(LockAcquisitionMode.PESSIMISTIC, LockStrategyType.PESSIMISTIC);
    }

    @Test
    void redisStrategyAcquiresInAscendingOrderAndReleasesAfterReservation() throws Exception {
        RedissonClient redissonClient = mock(RedissonClient.class);
        RLock seatTwoLock = mock(RLock.class);
        RLock seatSevenLock = mock(RLock.class);
        String seatTwoKey = "ticket-booking:event:1:seat:2";
        String seatSevenKey = "ticket-booking:event:1:seat:7";
        when(redissonClient.getLock(anyString())).thenAnswer(invocation ->
                Map.of(seatTwoKey, seatTwoLock, seatSevenKey, seatSevenLock)
                        .get(invocation.getArgument(0))
        );
        when(seatTwoLock.tryLock(0, Duration.ofMinutes(5).toMillis(), TimeUnit.MILLISECONDS))
                .thenReturn(true);
        when(seatSevenLock.tryLock(0, Duration.ofMinutes(5).toMillis(), TimeUnit.MILLISECONDS))
                .thenReturn(true);
        when(seatTwoLock.isHeldByCurrentThread()).thenReturn(true);
        when(seatSevenLock.isHeldByCurrentThread()).thenReturn(true);
        LockResponse expected = new LockResponse(
                44L, UUID.randomUUID(), null, List.of(2L, 7L), LockStrategyType.REDIS
        );
        when(seatReservationService.reserveSeats(
                any(LockRequest.class),
                eq(LockAcquisitionMode.OPTIMISTIC),
                eq(LockStrategyType.REDIS)
        )).thenReturn(expected);

        RedisDistributedLockStrategy strategy = new RedisDistributedLockStrategy(
                redissonClient, seatReservationService, Duration.ofMinutes(5)
        );
        LockResponse actual = strategy.acquireLock(new LockRequest(1L, List.of(7L, 2L)));

        assertSame(expected, actual);
        ArgumentCaptor<LockRequest> requestCaptor = ArgumentCaptor.forClass(LockRequest.class);
        InOrder order = inOrder(
                redissonClient, seatTwoLock, seatSevenLock, seatReservationService
        );
        order.verify(redissonClient).getLock(seatTwoKey);
        order.verify(seatTwoLock).tryLock(0, Duration.ofMinutes(5).toMillis(), TimeUnit.MILLISECONDS);
        order.verify(redissonClient).getLock(seatSevenKey);
        order.verify(seatSevenLock).tryLock(0, Duration.ofMinutes(5).toMillis(), TimeUnit.MILLISECONDS);
        order.verify(seatReservationService).reserveSeats(
                requestCaptor.capture(),
                eq(LockAcquisitionMode.OPTIMISTIC),
                eq(LockStrategyType.REDIS)
        );
        assertEquals(List.of(2L, 7L), requestCaptor.getValue().seatIds());
        order.verify(seatSevenLock).isHeldByCurrentThread();
        order.verify(seatSevenLock).unlock();
        order.verify(seatTwoLock).isHeldByCurrentThread();
        order.verify(seatTwoLock).unlock();
    }

    private void verifySortedReservation(
            LockAcquisitionMode mode,
            LockStrategyType strategyType
    ) {
        ArgumentCaptor<LockRequest> requestCaptor = ArgumentCaptor.forClass(LockRequest.class);
        verify(seatReservationService).reserveSeats(
                requestCaptor.capture(),
                eq(mode),
                eq(strategyType)
        );
        assertEquals(List.of(2L, 5L, 9L), requestCaptor.getValue().seatIds());
    }
}
