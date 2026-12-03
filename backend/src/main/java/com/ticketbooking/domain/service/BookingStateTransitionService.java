package com.ticketbooking.domain.service;

import com.ticketbooking.domain.exception.IdempotencyConflictException;
import com.ticketbooking.domain.exception.SeatAlreadyBookedException;
import com.ticketbooking.domain.exception.SeatAlreadyLockedException;
import com.ticketbooking.domain.model.Booking;
import com.ticketbooking.domain.model.BookingStatus;
import com.ticketbooking.domain.model.Seat;
import com.ticketbooking.domain.model.SeatStatus;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Component
public class BookingStateTransitionService {

    public void lockSeats(Booking booking, List<Seat> seats) {
        for (Seat seat : seats) {
            if (seat.getStatus() == SeatStatus.BOOKED) {
                throw new SeatAlreadyBookedException("Seat " + seat.getId() + " is already booked.");
            }
            if (seat.getStatus() == SeatStatus.LOCKED) {
                throw new SeatAlreadyLockedException("Seat " + seat.getId() + " is already locked.");
            }
        }
        for (Seat seat : seats) {
            seat.setStatus(SeatStatus.LOCKED);
            seat.setBooking(booking);
        }
    }

    public void confirmBooking(
            Booking booking,
            List<Seat> seats,
            String idempotencyKey,
            Instant confirmedAt
    ) {
        if (booking.getStatus() != BookingStatus.LOCKED
                || seats.isEmpty()
                || seats.stream().anyMatch(seat ->
                seat.getStatus() != SeatStatus.LOCKED
                        || seat.getBooking() == null
                        || !booking.getId().equals(seat.getBooking().getId()))) {
            throw new IdempotencyConflictException(
                    "The booking no longer owns all of its reserved seats."
            );
        }

        booking.setIdempotencyKey(idempotencyKey);
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setConfirmedAt(confirmedAt);
        for (Seat seat : seats) {
            seat.setStatus(SeatStatus.BOOKED);
        }
    }

    public void expireBooking(Booking booking, List<Seat> seats) {
        for (Seat seat : seats) {
            if (seat.getStatus() == SeatStatus.LOCKED
                    && seat.getBooking() != null
                    && booking.getId().equals(seat.getBooking().getId())) {
                seat.setStatus(SeatStatus.AVAILABLE);
                seat.setBooking(null);
            }
        }
        booking.setStatus(BookingStatus.EXPIRED);
    }
}
