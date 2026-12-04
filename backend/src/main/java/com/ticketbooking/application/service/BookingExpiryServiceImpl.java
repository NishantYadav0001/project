package com.ticketbooking.application.service;

import com.ticketbooking.domain.model.Booking;
import com.ticketbooking.domain.model.BookingStatus;
import com.ticketbooking.domain.model.Seat;
import com.ticketbooking.domain.service.BookingStateTransitionService;
import com.ticketbooking.infrastructure.persistence.repository.BookingRepository;
import com.ticketbooking.infrastructure.persistence.repository.SeatRepository;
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
    private final BookingStateTransitionService stateTransitions;
    private final SeatUpdatePublisher seatUpdatePublisher;

    public BookingExpiryServiceImpl(
            BookingRepository bookingRepository,
            SeatRepository seatRepository,
            BookingStateTransitionService stateTransitions,
            SeatUpdatePublisher seatUpdatePublisher
    ) {
        this.bookingRepository = bookingRepository;
        this.seatRepository = seatRepository;
        this.stateTransitions = stateTransitions;
        this.seatUpdatePublisher = seatUpdatePublisher;
    }

    @Override
    @Transactional
    public int expireExpiredBookings() {
        List<Booking> expiredBookings = bookingRepository.findExpiredForUpdate(
                BookingStatus.LOCKED,
                Instant.now()
        );
        if (expiredBookings.isEmpty()) {
            return 0;
        }

        Map<Long, List<Long>> releasedSeatsByEvent = new LinkedHashMap<>();
        for (Booking booking : expiredBookings) {
            Long eventId = booking.getEvent().getId();
            List<Seat> seats = seatRepository.findAllByBookingIdOrderByIdAsc(booking.getId());
            List<Long> releasedSeatIds = seats.stream().map(Seat::getId).toList();
            stateTransitions.expireBooking(booking, seats);
            seatRepository.saveAll(seats);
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
