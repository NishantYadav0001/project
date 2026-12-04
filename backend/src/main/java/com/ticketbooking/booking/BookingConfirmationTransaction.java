package com.ticketbooking.booking;

import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.IdempotencyService;
import com.ticketbooking.domain.exception.BookingNotFoundException;
import com.ticketbooking.domain.exception.InvalidLockTokenException;
import com.ticketbooking.inventory.Seat;
import com.ticketbooking.inventory.SeatRepository;
import com.ticketbooking.inventory.SeatStateMachine;
import com.ticketbooking.inventory.SeatStatus;
import com.ticketbooking.application.service.SeatUpdatePublisher;
import com.ticketbooking.infrastructure.persistence.IdempotencyKeyLock;
import com.ticketbooking.notification.BookingConfirmedEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class BookingConfirmationTransaction {

    private static final String ENDPOINT_PREFIX = "POST:/api/bookings/";
    private static final int SUCCESS = 200;
    private static final int CONFLICT = 409;

    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final SeatRepository seatRepository;
    private final SeatStateMachine seatStateMachine;
    private final IdempotencyKeyLock idempotencyKeyLock;
    private final IdempotencyService idempotencyService;
    private final SeatUpdatePublisher seatUpdatePublisher;
    private final BookingConfirmedEventPublisher bookingConfirmedEventPublisher;

    public BookingConfirmationTransaction(
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository,
            SeatRepository seatRepository,
            SeatStateMachine seatStateMachine,
            IdempotencyKeyLock idempotencyKeyLock,
            IdempotencyService idempotencyService,
            SeatUpdatePublisher seatUpdatePublisher,
            BookingConfirmedEventPublisher bookingConfirmedEventPublisher
    ) {
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.seatRepository = seatRepository;
        this.seatStateMachine = seatStateMachine;
        this.idempotencyKeyLock = idempotencyKeyLock;
        this.idempotencyService = idempotencyService;
        this.seatUpdatePublisher = seatUpdatePublisher;
        this.bookingConfirmedEventPublisher = bookingConfirmedEventPublisher;
    }

    @Transactional
    public IdempotencyResult<BookingOperationResponse> confirm(
            Long bookingId,
            BookingConfirmationRequest request,
            String idempotencyKey,
            String paymentReference
    ) {
        String endpoint = endpoint(bookingId);
        idempotencyKeyLock.acquire(idempotencyKey);
        var existing = idempotencyService.find(
                idempotencyKey,
                endpoint,
                request,
                BookingOperationResponse.class
        );
        if (existing.isPresent()) {
            return existing.get();
        }

        List<BookingSeat> claims = bookingSeatRepository.findActiveClaimsByBookingId(bookingId);
        List<Long> seatIds = claims.stream()
                .map(claim -> claim.getSeat().getId())
                .sorted()
                .toList();
        List<Seat> seats = seatIds.isEmpty()
                ? List.of()
                : seatRepository.findAllByIdsForUpdate(seatIds);

        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new BookingNotFoundException(
                        "Booking " + bookingId + " was not found."
                ));
        verifyOwner(booking, request.userId());
        if (booking.getStatus() == BookingStatus.CONFIRMED) {
            BookingOperationResponse response = response(
                    booking, seatIds, "Booking is already confirmed."
            );
            return store(idempotencyKey, endpoint, request, CONFLICT, response);
        }
        claims = bookingSeatRepository.findActiveClaimsByBookingId(bookingId);

        Instant now = Instant.now();
        boolean ownsAllSeats = booking.getStatus() == BookingStatus.PENDING
                && booking.getLockExpiresAt().isAfter(now)
                && !seatIds.isEmpty()
                && seats.size() == seatIds.size()
                && seats.stream().allMatch(seat ->
                        seat.getStatus() == SeatStatus.LOCKED
                                && request.userId().equals(seat.getLockedBy())
                                && seat.getHoldExpiresAt() != null
                                && seat.getHoldExpiresAt().isAfter(now));

        if (!ownsAllSeats) {
            List<Long> releasedIds = seatStateMachine.releaseOwnedSeats(booking, seats);
            claims.forEach(claim -> claim.release(now));
            seatStateMachine.markRefundRequired(booking, paymentReference);
            seatRepository.saveAllAndFlush(seats);
            bookingSeatRepository.saveAll(claims);
            bookingRepository.saveAndFlush(booking);
            publishSeatUpdates(booking, "AVAILABLE", releasedIds);
            BookingOperationResponse response = response(
                    booking,
                    releasedIds,
                    "Payment succeeded after the seat hold expired or ownership was lost; refund required."
            );
            return store(idempotencyKey, endpoint, request, CONFLICT, response);
        }

        seatStateMachine.confirmBooking(booking, seats, idempotencyKey, now);
        booking.setPaymentReference(paymentReference);
        seatRepository.saveAllAndFlush(seats);
        bookingRepository.saveAndFlush(booking);
        BookingOperationResponse response = response(
                booking, seatIds, "Booking confirmed."
        );
        publishSeatUpdates(booking, "BOOKED", seatIds);
        bookingConfirmedEventPublisher.publish(
                booking.getId(),
                booking.getShow().getEvent().getId(),
                seatIds,
                now
        );
        return store(idempotencyKey, endpoint, request, SUCCESS, response);
    }

    @Transactional
    public IdempotencyResult<BookingOperationResponse> recordPaymentFailure(
            Long bookingId,
            BookingConfirmationRequest request,
            String idempotencyKey,
            String message
    ) {
        String endpoint = endpoint(bookingId);
        idempotencyKeyLock.acquire(idempotencyKey);
        var existing = idempotencyService.find(
                idempotencyKey,
                endpoint,
                request,
                BookingOperationResponse.class
        );
        if (existing.isPresent()) {
            return existing.get();
        }
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new BookingNotFoundException(
                        "Booking " + bookingId + " was not found."
                ));
        verifyOwner(booking, request.userId());
        BookingOperationResponse response = response(
                booking,
                activeSeatIds(bookingId),
                message
        );
        return store(idempotencyKey, endpoint, request, 402, response);
    }

    private List<Long> activeSeatIds(Long bookingId) {
        return bookingSeatRepository.findActiveClaimsByBookingId(bookingId).stream()
                .map(claim -> claim.getSeat().getId())
                .sorted()
                .toList();
    }

    private void verifyOwner(Booking booking, String userId) {
        if (!booking.getUserId().equals(userId)) {
            throw new InvalidLockTokenException("Booking does not belong to this user.");
        }
    }

    private BookingOperationResponse response(
            Booking booking,
            List<Long> seatIds,
            String message
    ) {
        return new BookingOperationResponse(
                booking.getId(),
                booking.getStatus(),
                seatIds,
                booking.getPaymentReference(),
                Instant.now(),
                message
        );
    }

    private IdempotencyResult<BookingOperationResponse> store(
            String key,
            String endpoint,
            BookingConfirmationRequest request,
            int status,
            BookingOperationResponse response
    ) {
        idempotencyService.store(key, endpoint, request, status, response);
        return new IdempotencyResult<>(status, response);
    }

    private void publishSeatUpdates(Booking booking, String status, List<Long> seatIds) {
        if (!seatIds.isEmpty()) {
            seatUpdatePublisher.publishAfterCommit(
                    booking.getShow().getEvent().getId(), status, seatIds
            );
        }
    }

    private String endpoint(Long bookingId) {
        return ENDPOINT_PREFIX + bookingId + "/confirm";
    }
}
