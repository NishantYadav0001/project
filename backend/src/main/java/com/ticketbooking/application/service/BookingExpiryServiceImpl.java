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
import java.util.Optional;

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
        List<Booking> expiredBookings = bookingRepository.findExpired(
                BookingStatus.PENDING,
                Instant.now()
        );
        if (expiredBookings.isEmpty()) {
            return 0;
        }

        Map<Long, List<Long>> releasedSeatsByEvent = new LinkedHashMap<>();
        int expiredCount = 0;
        for (Booking candidate : expiredBookings) {
            List<BookingSeat> claims =
                    bookingSeatRepository.findActiveClaimsByBookingId(candidate.getId());
            List<Long> seatIds = claims.stream()
                    .map(claim -> claim.getSeat().getId())
                    .sorted()
                    .toList();
            List<Seat> seats = seatIds.isEmpty()
                    ? List.of()
                    : seatRepository.findAllByIdsForUpdate(seatIds);
            Optional<Booking> lockedBooking =
                    bookingRepository.findByIdForUpdate(candidate.getId());
            Instant now = Instant.now();
            if (lockedBooking.isEmpty()) {
                continue;
            }
            Booking booking = lockedBooking.get();
            if (booking.getStatus() != BookingStatus.PENDING
                    || booking.getLockExpiresAt().isAfter(now)) {
                continue;
            }
            claims = bookingSeatRepository.findActiveClaimsByBookingId(booking.getId());
            Long eventId = booking.getShow().getEvent().getId();
            List<Long> releasedSeatIds = stateTransitions.expireBooking(booking, seats);
            seatRepository.saveAllAndFlush(seats);
            claims.forEach(claim -> claim.release(now));
            bookingSeatRepository.saveAll(claims);
            bookingRepository.saveAndFlush(booking);
            if (!releasedSeatIds.isEmpty()) {
                releasedSeatsByEvent
                        .computeIfAbsent(eventId, ignored -> new ArrayList<>())
                        .addAll(releasedSeatIds);
            }
            expiredCount++;
        }

        releasedSeatsByEvent.forEach((eventId, seatIds) ->
                seatUpdatePublisher.publishAfterCommit(eventId, "EXPIRED", seatIds)
        );
        return expiredCount;
    }
}
