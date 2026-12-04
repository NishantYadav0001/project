package com.ticketbooking.booking;

import com.ticketbooking.application.service.SeatUpdatePublisher;
import com.ticketbooking.domain.exception.BookingNotFoundException;
import com.ticketbooking.domain.exception.IdempotencyConflictException;
import com.ticketbooking.domain.exception.InvalidLockTokenException;
import com.ticketbooking.inventory.Seat;
import com.ticketbooking.inventory.SeatRepository;
import com.ticketbooking.inventory.SeatStateMachine;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class BookingReleaseTransaction {

    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final SeatRepository seatRepository;
    private final SeatStateMachine seatStateMachine;
    private final SeatUpdatePublisher seatUpdatePublisher;

    public BookingReleaseTransaction(
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository,
            SeatRepository seatRepository,
            SeatStateMachine seatStateMachine,
            SeatUpdatePublisher seatUpdatePublisher
    ) {
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.seatRepository = seatRepository;
        this.seatStateMachine = seatStateMachine;
        this.seatUpdatePublisher = seatUpdatePublisher;
    }

    @Transactional
    public BookingOperationResponse release(Long bookingId, String userId) {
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
        if (!booking.getUserId().equals(userId)) {
            throw new InvalidLockTokenException("Booking does not belong to this user.");
        }
        if (booking.getStatus() != BookingStatus.PENDING) {
            throw new IdempotencyConflictException(
                    "Only pending bookings can be released."
            );
        }
        claims = bookingSeatRepository.findActiveClaimsByBookingId(bookingId);
        Instant now = Instant.now();
        List<Long> releasedIds = seatStateMachine.releaseOwnedSeats(booking, seats);
        claims.forEach(claim -> claim.release(now));
        booking.setStatus(BookingStatus.CANCELLED);
        seatRepository.saveAllAndFlush(seats);
        bookingSeatRepository.saveAll(claims);
        bookingRepository.saveAndFlush(booking);
        if (!releasedIds.isEmpty()) {
            seatUpdatePublisher.publishAfterCommit(
                    booking.getShow().getEvent().getId(), "AVAILABLE", releasedIds
            );
        }
        return new BookingOperationResponse(
                booking.getId(),
                booking.getStatus(),
                releasedIds,
                booking.getPaymentReference(),
                now,
                "Booking released."
        );
    }
}
