package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.LockRequest;
import com.ticketbooking.api.dto.LockResponse;
import com.ticketbooking.domain.exception.EventNotFoundException;
import com.ticketbooking.domain.exception.InvalidBookingRequestException;
import com.ticketbooking.domain.exception.SeatAlreadyLockedException;
import com.ticketbooking.domain.exception.SeatNotFoundException;
import com.ticketbooking.domain.model.Booking;
import com.ticketbooking.domain.model.Event;
import com.ticketbooking.domain.model.LockAcquisitionMode;
import com.ticketbooking.domain.model.LockStrategyType;
import com.ticketbooking.domain.model.Seat;
import com.ticketbooking.domain.service.BookingStateTransitionService;
import com.ticketbooking.infrastructure.persistence.repository.BookingRepository;
import com.ticketbooking.infrastructure.persistence.repository.EventRepository;
import com.ticketbooking.infrastructure.persistence.repository.SeatRepository;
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
    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;
    private final BookingStateTransitionService stateTransitions;
    private final SeatUpdatePublisher seatUpdatePublisher;
    private final Duration holdDuration;

    public SeatReservationServiceImpl(
            EventRepository eventRepository,
            SeatRepository seatRepository,
            BookingRepository bookingRepository,
            BookingStateTransitionService stateTransitions,
            SeatUpdatePublisher seatUpdatePublisher,
            @Value("${app.booking.hold-duration:PT5M}") Duration holdDuration
    ) {
        this.eventRepository = eventRepository;
        this.seatRepository = seatRepository;
        this.bookingRepository = bookingRepository;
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

        List<Seat> seats = acquisitionMode == LockAcquisitionMode.PESSIMISTIC
                ? seatRepository.findAllByEventIdAndIdsForUpdate(request.eventId(), seatIds)
                : seatRepository.findAllByEventIdAndIdInOrderByIdAsc(request.eventId(), seatIds);

        if (seats.size() != seatIds.size()) {
            throw new SeatNotFoundException("One or more requested seats were not found for this event.");
        }

        Instant expiresAt = Instant.now().plus(holdDuration);
        Booking booking = bookingRepository.saveAndFlush(
                new Booking(event, UUID.randomUUID(), expiresAt)
        );

        stateTransitions.lockSeats(booking, seats);

        try {
            seatRepository.saveAllAndFlush(seats);
        } catch (OptimisticLockingFailureException exception) {
            throw new SeatAlreadyLockedException(
                    "One or more requested seats were locked by another booking."
            );
        }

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
