package com.ticketbooking.booking;

import com.ticketbooking.application.service.SeatUpdatePublisher;
import com.ticketbooking.common.IdempotencyService;
import com.ticketbooking.domain.exception.SeatAlreadyLockedException;
import com.ticketbooking.event.Event;
import com.ticketbooking.event.Show;
import com.ticketbooking.event.ShowRepository;
import com.ticketbooking.infrastructure.persistence.IdempotencyKeyLock;
import com.ticketbooking.inventory.LockAcquisitionMode;
import com.ticketbooking.inventory.Seat;
import com.ticketbooking.inventory.SeatRepository;
import com.ticketbooking.inventory.SeatStateMachine;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BookingReservationTransactionTest {

    @Test
    void jvmLocalRejectsAnAlreadyLockedSeat() {
        ShowRepository showRepository = mock(ShowRepository.class);
        SeatRepository seatRepository = mock(SeatRepository.class);
        BookingRepository bookingRepository = mock(BookingRepository.class);
        BookingSeatRepository bookingSeatRepository = mock(BookingSeatRepository.class);
        SeatStateMachine seatStateMachine = mock(SeatStateMachine.class);
        IdempotencyKeyLock idempotencyKeyLock = mock(IdempotencyKeyLock.class);
        IdempotencyService idempotencyService = mock(IdempotencyService.class);
        SeatUpdatePublisher seatUpdatePublisher = mock(SeatUpdatePublisher.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

        Show show = mock(Show.class);
        Event event = mock(Event.class);
        Seat seat = mock(Seat.class);
        when(show.getId()).thenReturn(1L);
        when(show.getEvent()).thenReturn(event);
        when(seat.getId()).thenReturn(7L);
        when(showRepository.findById(1L)).thenReturn(Optional.of(show));
        when(seatRepository.findAllByShowIdAndIdInOrderByIdAsc(1L, List.of(7L)))
                .thenReturn(List.of(seat));
        when(bookingSeatRepository.findActiveClaimsBySeatIds(List.of(7L)))
                .thenReturn(List.of());
        when(idempotencyService.find(
                eq("request-key"),
                eq("POST:/api/bookings/reserve"),
                any(ReserveBookingRequest.class),
                eq(BookingReservationResponse.class)
        )).thenReturn(Optional.empty());
        when(bookingRepository.saveAndFlush(any(Booking.class)))
                .thenReturn(mock(Booking.class));
        when(jdbcTemplate.queryForObject(
                anyString(),
                eq(String.class),
                any(),
                any()
        )).thenReturn("LOCKED");

        BookingReservationTransaction transaction = new BookingReservationTransaction(
                showRepository,
                seatRepository,
                bookingRepository,
                bookingSeatRepository,
                seatStateMachine,
                idempotencyKeyLock,
                idempotencyService,
                seatUpdatePublisher,
                jdbcTemplate,
                Duration.ofMinutes(5)
        );

        assertThrows(
                SeatAlreadyLockedException.class,
                () -> transaction.reserve(
                        new ReserveBookingRequest(1L, List.of(7L), "buyer"),
                        "request-key",
                        LockAcquisitionMode.JVM_LOCAL
                )
        );
    }
}
