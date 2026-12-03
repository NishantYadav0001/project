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
import java.util.List;

@Service
public class BookingExpiryServiceImpl implements BookingExpiryService {

    private final BookingRepository bookingRepository;
    private final SeatRepository seatRepository;
    private final BookingStateTransitionService stateTransitions;

    public BookingExpiryServiceImpl(
            BookingRepository bookingRepository,
            SeatRepository seatRepository,
            BookingStateTransitionService stateTransitions
    ) {
        this.bookingRepository = bookingRepository;
        this.seatRepository = seatRepository;
        this.stateTransitions = stateTransitions;
    }

    @Override
    @Transactional
    public int expireExpiredBookings() {
        List<Booking> expiredBookings = bookingRepository.findExpiredForUpdate(
                BookingStatus.LOCKED,
                Instant.now()
        );
        for (Booking booking : expiredBookings) {
            List<Seat> seats = seatRepository.findAllByBookingIdOrderByIdAsc(booking.getId());
            stateTransitions.expireBooking(booking, seats);
            seatRepository.saveAll(seats);
        }
        bookingRepository.saveAll(expiredBookings);
        return expiredBookings.size();
    }
}
