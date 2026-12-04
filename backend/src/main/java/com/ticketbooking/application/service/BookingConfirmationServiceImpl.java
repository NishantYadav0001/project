package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.BookingConfirmationResponse;
import com.ticketbooking.api.dto.ConfirmBookingRequest;
import com.ticketbooking.booking.Booking;
import com.ticketbooking.booking.BookingRepository;
import com.ticketbooking.booking.BookingSeat;
import com.ticketbooking.booking.BookingSeatRepository;
import com.ticketbooking.booking.BookingStatus;
import com.ticketbooking.inventory.Seat;
import com.ticketbooking.inventory.SeatRepository;
import com.ticketbooking.inventory.SeatStateMachine;
import com.ticketbooking.domain.exception.BookingNotFoundException;
import com.ticketbooking.domain.exception.CheckoutInterruptedException;
import com.ticketbooking.domain.exception.IdempotencyConflictException;
import com.ticketbooking.domain.exception.InvalidBookingRequestException;
import com.ticketbooking.domain.exception.InvalidLockTokenException;
import com.ticketbooking.domain.exception.LockExpiredException;
import com.ticketbooking.infrastructure.persistence.IdempotencyKeyLock;
import com.ticketbooking.notification.BookingConfirmedEventPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class BookingConfirmationServiceImpl implements BookingConfirmationService {

    private final BookingRepository bookingRepository;
    private final SeatRepository seatRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final IdempotencyKeyLock idempotencyKeyLock;
    private final SeatStateMachine stateTransitions;
    private final SeatUpdatePublisher seatUpdatePublisher;
    private final BookingConfirmedEventPublisher bookingConfirmedEventPublisher;
    private final Duration checkoutDelay;

    public BookingConfirmationServiceImpl(
            BookingRepository bookingRepository,
            SeatRepository seatRepository,
            BookingSeatRepository bookingSeatRepository,
            IdempotencyKeyLock idempotencyKeyLock,
            SeatStateMachine stateTransitions,
            SeatUpdatePublisher seatUpdatePublisher,
            BookingConfirmedEventPublisher bookingConfirmedEventPublisher,
            @Value("${app.booking.checkout-delay:200ms}") Duration checkoutDelay
    ) {
        this.bookingRepository = bookingRepository;
        this.seatRepository = seatRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.idempotencyKeyLock = idempotencyKeyLock;
        this.stateTransitions = stateTransitions;
        this.seatUpdatePublisher = seatUpdatePublisher;
        this.bookingConfirmedEventPublisher = bookingConfirmedEventPublisher;
        this.checkoutDelay = checkoutDelay;
    }

    @Override
    @Transactional
    public BookingConfirmationResponse confirmBooking(
            ConfirmBookingRequest request,
            String idempotencyKey
    ) {
        validateRequest(request, idempotencyKey);
        idempotencyKeyLock.acquire(idempotencyKey);

        Booking existingKeyBooking = bookingRepository.findByIdempotencyKey(idempotencyKey)
                .orElse(null);
        if (existingKeyBooking != null) {
            validateOwnership(existingKeyBooking, request);
            if (existingKeyBooking.getStatus() == BookingStatus.CONFIRMED) {
                return toResponse(existingKeyBooking);
            }
            throw new IdempotencyConflictException(
                    "The idempotency key is already associated with this booking."
            );
        }

        Booking booking = bookingRepository.findByIdForUpdate(request.bookingId())
                .orElseThrow(() -> new BookingNotFoundException(
                        "Booking " + request.bookingId() + " was not found."
                ));
        validateOwnership(booking, request);

        if (booking.getStatus() == BookingStatus.EXPIRED
                || !booking.getLockExpiresAt().isAfter(Instant.now())) {
            throw new LockExpiredException("The booking hold has expired.");
        }
        if (booking.getStatus() != BookingStatus.PENDING) {
            throw new IdempotencyConflictException(
                    "The booking has already been confirmed with a different idempotency key."
            );
        }

        List<BookingSeat> claims =
                bookingSeatRepository.findActiveClaimsByBookingId(booking.getId());
        List<Seat> seats = claims.stream().map(BookingSeat::getSeat).toList();
        simulateCheckoutDelay();
        if (!booking.getLockExpiresAt().isAfter(Instant.now())) {
            throw new LockExpiredException("The booking hold expired during checkout.");
        }

        Instant confirmedAt = Instant.now();
        stateTransitions.confirmBooking(booking, seats, idempotencyKey, confirmedAt);

        bookingRepository.saveAndFlush(booking);
        seatRepository.saveAllAndFlush(seats);
        Long eventId = booking.getShow().getEvent().getId();
        List<Long> confirmedSeatIds = seats.stream().map(Seat::getId).toList();
        seatUpdatePublisher.publishAfterCommit(eventId, "CONFIRMED", confirmedSeatIds);
        bookingConfirmedEventPublisher.publish(
                booking.getId(), eventId, confirmedSeatIds, confirmedAt
        );
        return new BookingConfirmationResponse(
                booking.getId(),
                booking.getStatus(),
                confirmedSeatIds,
                confirmedAt
        );
    }

    private void validateRequest(ConfirmBookingRequest request, String idempotencyKey) {
        if (request == null || request.bookingId() == null || request.lockToken() == null) {
            throw new InvalidBookingRequestException("Booking ID and lock token are required.");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()
                || idempotencyKey.length() > 128) {
            throw new InvalidBookingRequestException(
                    "Idempotency-Key must contain between 1 and 128 characters."
            );
        }
    }

    private void validateOwnership(Booking booking, ConfirmBookingRequest request) {
        if (!booking.getId().equals(request.bookingId())) {
            throw new IdempotencyConflictException(
                    "The idempotency key belongs to a different booking."
            );
        }
        UUID providedToken = request.lockToken();
        if (!booking.getLockToken().equals(providedToken)) {
            throw new InvalidLockTokenException("The lock token does not own this booking.");
        }
    }

    private void simulateCheckoutDelay() {
        if (checkoutDelay.isZero() || checkoutDelay.isNegative()) {
            return;
        }
        try {
            Thread.sleep(checkoutDelay.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new CheckoutInterruptedException("Checkout was interrupted.", exception);
        }
    }

    private BookingConfirmationResponse toResponse(Booking booking) {
        List<Long> seatIds = bookingSeatRepository.findActiveClaimsByBookingId(booking.getId())
                .stream()
                .map(BookingSeat::getSeat)
                .map(Seat::getId)
                .toList();
        return new BookingConfirmationResponse(
                booking.getId(),
                booking.getStatus(),
                seatIds,
                booking.getConfirmedAt()
        );
    }
}
