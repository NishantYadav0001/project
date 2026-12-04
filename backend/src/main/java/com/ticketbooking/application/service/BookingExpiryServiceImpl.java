package com.ticketbooking.application.service;

import com.ticketbooking.booking.Booking;
import com.ticketbooking.booking.BookingRepository;
import com.ticketbooking.booking.BookingSeat;
import com.ticketbooking.booking.BookingSeatRepository;
import com.ticketbooking.booking.BookingStatus;
import com.ticketbooking.inventory.Seat;
import com.ticketbooking.inventory.SeatRepository;
import com.ticketbooking.inventory.SeatStateMachine;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class BookingExpiryServiceImpl implements BookingExpiryService {

    private final BookingRepository bookingRepository;
    private final SeatRepository seatRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final SeatStateMachine stateTransitions;
    private final SeatUpdatePublisher seatUpdatePublisher;

    public BookingExpiryServiceImpl(
            BookingRepository bookingRepository,
            SeatRepository seatRepository,
            BookingSeatRepository bookingSeatRepository,
            SeatStateMachine stateTransitions,
            SeatUpdatePublisher seatUpdatePublisher
    ) {
        this.bookingRepository = bookingRepository;
        this.seatRepository = seatRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.stateTransitions = stateTransitions;
        this.seatUpdatePublisher = seatUpdatePublisher;
    }

    @Override
    @Transactional
    public int expireExpiredBookings() {
        List<Booking> expiredBookings = bookingRepository.findExpiredForUpdate(
                BookingStatus.PENDING,
                Instant.now()
        );
        if (expiredBookings.isEmpty()) {
            return 0;
        }

        Map<Long, List<Long>> releasedSeatsByEvent = new LinkedHashMap<>();
        for (Booking booking : expiredBookings) {
            Long eventId = booking.getShow().getEvent().getId();
            List<BookingSeat> claims =
                    bookingSeatRepository.findActiveClaimsByBookingId(booking.getId());
            List<Seat> seats = claims.stream().map(BookingSeat::getSeat).toList();
            List<Long> releasedSeatIds = seats.stream().map(Seat::getId).toList();
            stateTransitions.expireBooking(booking, seats);
            seatRepository.saveAll(seats);
            claims.forEach(claim -> claim.release(Instant.now()));
            bookingSeatRepository.saveAll(claims);
            releasedSeatsByEvent
                    .computeIfAbsent(eventId, ignored -> new ArrayList<>())
                    .addAll(releasedSeatIds);
        }
        bookingRepository.saveAll(expiredBookings);

        releasedSeatsByEvent.forEach((eventId, seatIds) ->
                seatUpdatePublisher.publishAfterCommit(eventId, "EXPIRED", seatIds)
        );
        return expiredBookings.size();
    }
}
