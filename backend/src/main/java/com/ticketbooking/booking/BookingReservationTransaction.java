package com.ticketbooking.booking;

import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.IdempotencyService;
import com.ticketbooking.domain.exception.InvalidBookingRequestException;
import com.ticketbooking.domain.exception.SeatAlreadyLockedException;
import com.ticketbooking.domain.exception.SeatNotFoundException;
import com.ticketbooking.event.Event;
import com.ticketbooking.event.Show;
import com.ticketbooking.event.ShowRepository;
import com.ticketbooking.infrastructure.persistence.IdempotencyKeyLock;
import com.ticketbooking.inventory.LockAcquisitionMode;
import com.ticketbooking.inventory.Seat;
import com.ticketbooking.inventory.SeatRepository;
import com.ticketbooking.inventory.SeatStateMachine;
import com.ticketbooking.inventory.SeatStatus;
import com.ticketbooking.application.service.SeatUpdatePublisher;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

@Service
public class BookingReservationTransaction {

    private static final String ENDPOINT = "POST:/api/bookings/reserve";
    private static final int CREATED = 201;

    private final ShowRepository showRepository;
    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final SeatStateMachine seatStateMachine;
    private final IdempotencyKeyLock idempotencyKeyLock;
    private final IdempotencyService idempotencyService;
    private final SeatUpdatePublisher seatUpdatePublisher;
    private final java.time.Duration holdDuration;
    private final JdbcTemplate jdbcTemplate;

    public BookingReservationTransaction(
            ShowRepository showRepository,
            SeatRepository seatRepository,
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository,
            SeatStateMachine seatStateMachine,
            IdempotencyKeyLock idempotencyKeyLock,
            IdempotencyService idempotencyService,
            SeatUpdatePublisher seatUpdatePublisher,
            JdbcTemplate jdbcTemplate,
            @org.springframework.beans.factory.annotation.Value(
                    "${app.booking.hold-duration:PT5M}"
            ) java.time.Duration holdDuration
    ) {
        this.showRepository = showRepository;
        this.seatRepository = seatRepository;
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.seatStateMachine = seatStateMachine;
        this.idempotencyKeyLock = idempotencyKeyLock;
        this.idempotencyService = idempotencyService;
        this.seatUpdatePublisher = seatUpdatePublisher;
        this.holdDuration = holdDuration;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public IdempotencyResult<BookingReservationResponse> reserve(
            ReserveBookingRequest request,
            String idempotencyKey,
            LockAcquisitionMode acquisitionMode
    ) {
        validateRequest(request, idempotencyKey);
        ReserveBookingRequest normalizedRequest = request.normalized();
        idempotencyKeyLock.acquire(idempotencyKey);
        var existingResponse = idempotencyService.find(
                idempotencyKey,
                ENDPOINT,
                normalizedRequest,
                BookingReservationResponse.class
        );
        if (existingResponse.isPresent()) {
            return existingResponse.get();
        }

        List<Long> seatIds = normalizedRequest.seatIds();
        if (new HashSet<>(seatIds).size() != seatIds.size()) {
            throw new InvalidBookingRequestException("Seat IDs must not contain duplicates.");
        }

        Show show = showRepository.findById(request.showId())
                .orElseThrow(() -> new com.ticketbooking.domain.exception.EventNotFoundException(
                        "Show " + request.showId() + " was not found."
                ));
        List<Seat> seats = acquisitionMode == LockAcquisitionMode.PESSIMISTIC
                ? seatRepository.findAllByShowIdAndIdsForUpdate(show.getId(), seatIds)
                : seatRepository.findAllByShowIdAndIdInOrderByIdAsc(show.getId(), seatIds);
        if (seats.size() != seatIds.size()) {
            throw new SeatNotFoundException("One or more requested seats were not found for this show.");
        }

        releaseExpiredClaims(seatIds, Instant.now());
        Instant expiresAt = Instant.now().plus(holdDuration);
        Booking booking = bookingRepository.saveAndFlush(new Booking(
                show, request.userId(), UUID.randomUUID(), expiresAt
        ));
        if (acquisitionMode == LockAcquisitionMode.NAIVE
                || acquisitionMode == LockAcquisitionMode.JVM_LOCAL
                || acquisitionMode == LockAcquisitionMode.NONE) {
            for (Seat seat : seats) {
                if (acquisitionMode == LockAcquisitionMode.NAIVE
                        || acquisitionMode == LockAcquisitionMode.JVM_LOCAL) {
                    String status = jdbcTemplate.queryForObject(
                            "SELECT status FROM seats WHERE id = ? AND show_id = ?",
                            String.class,
                            seat.getId(),
                            show.getId()
                    );
                    if (!"AVAILABLE".equals(status)) {
                        throw status.equals("BOOKED")
                                ? new com.ticketbooking.domain.exception.SeatAlreadyBookedException(
                                        "Seat " + seat.getId() + " is already booked.")
                                : new com.ticketbooking.domain.exception.SeatAlreadyLockedException(
                                        "Seat " + seat.getId() + " is already locked.");
                    }
                }
                jdbcTemplate.update("""
                        UPDATE seats
                        SET status = 'LOCKED', locked_by = ?, hold_expires_at = ?
                        WHERE id = ? AND show_id = ?
                        """,
                        request.userId(),
                        java.sql.Timestamp.from(expiresAt),
                        seat.getId(),
                        show.getId()
                );
                jdbcTemplate.update(
                        "INSERT INTO booking_seats (booking_id, seat_id) VALUES (?, ?)",
                        booking.getId(), seat.getId()
                );
            }
        } else if (acquisitionMode == LockAcquisitionMode.CONSTRAINT) {
            bookingSeatRepository.saveAllAndFlush(
                    seats.stream().map(seat -> new BookingSeat(booking, seat)).toList()
            );
            seatStateMachine.lockSeats(booking, seats);
            try {
                seatRepository.saveAllAndFlush(seats);
            } catch (OptimisticLockingFailureException exception) {
                throw new SeatAlreadyLockedException(
                        "One or more requested seats were locked by another booking."
                );
            }
        } else {
            seatStateMachine.lockSeats(booking, seats);
            try {
                seatRepository.saveAllAndFlush(seats);
            } catch (OptimisticLockingFailureException exception) {
                throw new SeatAlreadyLockedException(
                        "One or more requested seats were locked by another booking."
                );
            }

            bookingSeatRepository.saveAllAndFlush(
                    seats.stream().map(seat -> new BookingSeat(booking, seat)).toList()
            );
        }

        BookingReservationResponse response = new BookingReservationResponse(
                booking.getId(),
                show.getId(),
                booking.getUserId(),
                booking.getStatus(),
                seatIds,
                booking.getLockToken(),
                expiresAt
        );
        idempotencyService.store(
                idempotencyKey, ENDPOINT, normalizedRequest, CREATED, response
        );
        Event event = show.getEvent();
        seatUpdatePublisher.publishAfterCommit(event.getId(), "LOCKED", seatIds);
        return new IdempotencyResult<>(CREATED, response);
    }

    private void releaseExpiredClaims(List<Long> seatIds, Instant now) {
        List<BookingSeat> claims = bookingSeatRepository.findActiveClaimsBySeatIds(seatIds);
        for (BookingSeat claim : claims) {
            Seat seat = claim.getSeat();
            if (seat.getStatus() != SeatStatus.LOCKED
                    || seat.getHoldExpiresAt() == null
                    || seat.getHoldExpiresAt().isAfter(now)) {
                continue;
            }
            claim.release(now);
            Booking previousBooking = claim.getBooking();
            if (previousBooking.getStatus() == BookingStatus.PENDING) {
                previousBooking.setStatus(BookingStatus.EXPIRED);
            }
        }
        bookingSeatRepository.saveAll(claims);
    }

    private void validateRequest(ReserveBookingRequest request, String idempotencyKey) {
        if (request == null || request.showId() == null || request.userId() == null
                || request.userId().isBlank() || request.seatIds() == null
                || request.seatIds().isEmpty() || request.seatIds().size() > 50) {
            throw new InvalidBookingRequestException(
                    "A show, user, and between 1 and 50 seat IDs are required."
            );
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()
                || idempotencyKey.length() > 128) {
            throw new InvalidBookingRequestException(
                    "Idempotency-Key must contain between 1 and 128 characters."
            );
        }
        if (request.seatIds().stream().anyMatch(id -> id == null || id <= 0)) {
            throw new InvalidBookingRequestException("Seat IDs must be positive.");
        }
    }
}
