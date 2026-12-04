package com.ticketbooking.inventory;

import com.ticketbooking.booking.Booking;
import com.ticketbooking.domain.exception.SeatAlreadyBookedException;
import com.ticketbooking.domain.exception.SeatAlreadyLockedException;
import com.ticketbooking.event.Event;
import com.ticketbooking.event.Show;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SeatStateMachineTest {

    private final SeatStateMachine stateMachine = new SeatStateMachine();
    private final Show show = new Show(
            new Event("Test event", "Test venue"),
            Instant.now(),
            "Screen 1"
    );

    @Test
    void expiredLockCanBeReassignedToNewBookingOwner() {
        Instant expiresAt = Instant.now().plusSeconds(300);
        Booking booking = new Booking(show, "buyer-2", UUID.randomUUID(), expiresAt);
        Seat seat = new Seat(show, "A1");
        seat.setStatus(SeatStatus.LOCKED);
        seat.setLockedBy("buyer-1");
        seat.setHoldExpiresAt(Instant.now().minusSeconds(1));

        stateMachine.lockSeats(booking, List.of(seat));

        assertEquals(SeatStatus.LOCKED, seat.getStatus());
        assertEquals("buyer-2", seat.getLockedBy());
        assertEquals(expiresAt, seat.getHoldExpiresAt());
    }

    @Test
    void liveLockCannotBeReassigned() {
        Seat seat = new Seat(show, "A1");
        seat.setStatus(SeatStatus.LOCKED);
        seat.setLockedBy("buyer-1");
        seat.setHoldExpiresAt(Instant.now().plusSeconds(60));

        assertThrows(
                SeatAlreadyLockedException.class,
                () -> stateMachine.lockSeats(
                        new Booking(show, "buyer-2", UUID.randomUUID(), Instant.now().plusSeconds(300)),
                        List.of(seat)
                )
        );
    }

    @Test
    void bookedSeatCannotBeReassigned() {
        Seat seat = new Seat(show, "A1");
        seat.setStatus(SeatStatus.BOOKED);

        assertThrows(
                SeatAlreadyBookedException.class,
                () -> stateMachine.lockSeats(
                        new Booking(show, "buyer-2", UUID.randomUUID(), Instant.now().plusSeconds(300)),
                        List.of(seat)
                )
        );
    }

    @Test
    void releasedLockClearsOwnerAndExpiry() {
        Booking booking = new Booking(show, "buyer-1", UUID.randomUUID(), Instant.now().minusSeconds(1));
        Seat seat = new Seat(show, "A1");
        seat.setStatus(SeatStatus.LOCKED);
        seat.setLockedBy("buyer-1");
        seat.setHoldExpiresAt(booking.getLockExpiresAt());

        stateMachine.expireBooking(booking, List.of(seat));

        assertEquals(SeatStatus.AVAILABLE, seat.getStatus());
        assertNull(seat.getLockedBy());
        assertNull(seat.getHoldExpiresAt());
    }
}
