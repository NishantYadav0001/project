package com.ticketbooking.inventory;

import com.ticketbooking.booking.Booking;
import com.ticketbooking.booking.BookingStatus;
import com.ticketbooking.domain.exception.IdempotencyConflictException;
import com.ticketbooking.domain.exception.SeatAlreadyBookedException;
import com.ticketbooking.domain.exception.SeatAlreadyLockedException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Component
public class SeatStateMachine {

    public void lockSeats(Booking booking, List<Seat> seats) {
        for (Seat seat : seats) {
            if (seat.getStatus() == SeatStatus.BOOKED) {
                throw new SeatAlreadyBookedException("Seat " + seat.getId() + " is already booked.");
            }
            if (seat.getStatus() == SeatStatus.LOCKED
                    && (seat.getHoldExpiresAt() == null
                    || seat.getHoldExpiresAt().isAfter(Instant.now()))) {
                throw new SeatAlreadyLockedException("Seat " + seat.getId() + " is already locked.");
            }
        }
        for (Seat seat : seats) {
            seat.setStatus(SeatStatus.LOCKED);
            seat.setLockedBy(booking.getUserId());
            seat.setHoldExpiresAt(booking.getLockExpiresAt());
        }
    }

    public void confirmBooking(
            Booking booking,
            List<Seat> seats,
            String idempotencyKey,
            Instant confirmedAt
    ) {
        if (booking.getStatus() != BookingStatus.PENDING
                || seats.isEmpty()
                || seats.stream().anyMatch(seat ->
                seat.getStatus() != SeatStatus.LOCKED
                        || !booking.getUserId().equals(seat.getLockedBy())
                        || seat.getHoldExpiresAt() == null
                        || !seat.getHoldExpiresAt().isAfter(confirmedAt))) {
            throw new IdempotencyConflictException(
                    "The booking no longer owns all of its reserved seats."
            );
        }

        booking.setIdempotencyKey(idempotencyKey);
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setConfirmedAt(confirmedAt);
        for (Seat seat : seats) {
            seat.setStatus(SeatStatus.BOOKED);
            seat.setHoldExpiresAt(null);
        }
    }

    public List<Long> expireBooking(Booking booking, List<Seat> seats) {
        List<Long> releasedIds = releaseOwnedSeats(booking, seats);
        booking.setStatus(BookingStatus.EXPIRED);
        return releasedIds;
    }

    public List<Long> releaseOwnedSeats(Booking booking, List<Seat> seats) {
        List<Long> releasedIds = new ArrayList<>();
        for (Seat seat : seats) {
            if (seat.getStatus() == SeatStatus.LOCKED
                    && booking.getUserId().equals(seat.getLockedBy())) {
                seat.setStatus(SeatStatus.AVAILABLE);
                seat.setLockedBy(null);
                seat.setHoldExpiresAt(null);
                if (seat.getId() != null) {
                    releasedIds.add(seat.getId());
                }
            }
        }
        return List.copyOf(releasedIds);
    }

    public void markRefundRequired(Booking booking, String paymentReference) {
        booking.setStatus(BookingStatus.REFUND_REQUIRED);
        booking.setPaymentReference(paymentReference);
    }
}
