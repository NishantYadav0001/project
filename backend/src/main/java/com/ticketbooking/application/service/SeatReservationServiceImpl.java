package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.LockRequest;
import com.ticketbooking.api.dto.LockResponse;
import com.ticketbooking.booking.Booking;
import com.ticketbooking.booking.BookingRepository;
import com.ticketbooking.booking.BookingSeat;
import com.ticketbooking.booking.BookingSeatRepository;
import com.ticketbooking.booking.BookingStatus;
import com.ticketbooking.common.LockStrategyType;
import com.ticketbooking.event.Event;
import com.ticketbooking.event.EventRepository;
import com.ticketbooking.event.Show;
import com.ticketbooking.event.ShowRepository;
import com.ticketbooking.domain.exception.EventNotFoundException;
import com.ticketbooking.domain.exception.InvalidBookingRequestException;
import com.ticketbooking.domain.exception.SeatAlreadyLockedException;
import com.ticketbooking.domain.exception.SeatNotFoundException;
import com.ticketbooking.inventory.LockAcquisitionMode;
import com.ticketbooking.inventory.Seat;
import com.ticketbooking.inventory.SeatRepository;
import com.ticketbooking.inventory.SeatStateMachine;
import com.ticketbooking.inventory.SeatStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

@Service
public class SeatReservationServiceImpl implements SeatReservationService {

    private final EventRepository eventRepository;
    private final ShowRepository showRepository;
    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final SeatStateMachine stateTransitions;
    private final SeatUpdatePublisher seatUpdatePublisher;
    private final Duration holdDuration;

    public SeatReservationServiceImpl(
            EventRepository eventRepository,
            ShowRepository showRepository,
            SeatRepository seatRepository,
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository,
            SeatStateMachine stateTransitions,
            SeatUpdatePublisher seatUpdatePublisher,
            @Value("${app.booking.hold-duration:PT5M}") Duration holdDuration
    ) {
        this.eventRepository = eventRepository;
        this.showRepository = showRepository;
        this.seatRepository = seatRepository;
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.stateTransitions = stateTransitions;
        this.seatUpdatePublisher = seatUpdatePublisher;
        this.holdDuration = holdDuration;
    }

    @Override
    @Transactional
    public LockResponse reserveSeats(
            LockRequest request,
            LockAcquisitionMode acquisitionMode,
            LockStrategyType strategyType
    ) {
        if (request == null || request.eventId() == null || request.seatIds() == null
                || request.seatIds().isEmpty()) {
            throw new InvalidBookingRequestException("An event and at least one seat are required.");
        }

        List<Long> seatIds = request.sortedSeatIds();
        if (seatIds.size() > 50 || seatIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new InvalidBookingRequestException("Seat IDs must be positive and no more than 50 seats may be requested.");
        }
        if (new HashSet<>(seatIds).size() != seatIds.size()) {
            throw new InvalidBookingRequestException("Seat IDs must not contain duplicates.");
        }

        Event event = eventRepository.findById(request.eventId())
                .orElseThrow(() -> new EventNotFoundException(
                        "Event " + request.eventId() + " was not found."
                ));
        Show show = showRepository.findFirstByEventIdOrderByIdAsc(event.getId())
                .orElseThrow(() -> new EventNotFoundException(
                        "Event " + request.eventId() + " has no scheduled show."
                ));

        List<Seat> seats = acquisitionMode == LockAcquisitionMode.PESSIMISTIC
                ? seatRepository.findAllByShowIdAndIdsForUpdate(show.getId(), seatIds)
                : seatRepository.findAllByShowIdAndIdInOrderByIdAsc(show.getId(), seatIds);

        if (seats.size() != seatIds.size()) {
            throw new SeatNotFoundException("One or more requested seats were not found for this event.");
        }

        Instant now = Instant.now();
        List<BookingSeat> existingClaims =
                bookingSeatRepository.findActiveClaimsBySeatIds(seatIds);
        for (BookingSeat existingClaim : existingClaims) {
            Seat claimedSeat = existingClaim.getSeat();
            if (claimedSeat.getStatus() == SeatStatus.LOCKED
                    && claimedSeat.getHoldExpiresAt() != null
                    && !claimedSeat.getHoldExpiresAt().isAfter(now)) {
                existingClaim.release(now);
                if (existingClaim.getBooking().getStatus() == BookingStatus.PENDING) {
                    existingClaim.getBooking().setStatus(BookingStatus.EXPIRED);
                }
            }
        }
        bookingSeatRepository.saveAll(existingClaims);

        Instant expiresAt = Instant.now().plus(holdDuration);
        Booking booking = bookingRepository.saveAndFlush(new Booking(
                show, "legacy-user", UUID.randomUUID(), expiresAt
        ));

        stateTransitions.lockSeats(booking, seats);

        try {
            seatRepository.saveAllAndFlush(seats);
        } catch (OptimisticLockingFailureException exception) {
            throw new SeatAlreadyLockedException(
                    "One or more requested seats were locked by another booking."
            );
        }
        bookingSeatRepository.saveAll(
                seats.stream().map(seat -> new BookingSeat(booking, seat)).toList()
        );

        seatUpdatePublisher.publishAfterCommit(request.eventId(), "LOCKED", seatIds);

        return new LockResponse(
                booking.getId(),
                booking.getLockToken(),
                expiresAt,
                seatIds,
                strategyType
        );
    }
}
