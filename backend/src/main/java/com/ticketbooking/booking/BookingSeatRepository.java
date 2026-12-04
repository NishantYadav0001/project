package com.ticketbooking.booking;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BookingSeatRepository extends JpaRepository<BookingSeat, BookingSeatId> {

    @Query("""
            select bookingSeat from BookingSeat bookingSeat
            join fetch bookingSeat.seat
            where bookingSeat.booking.id = :bookingId
              and bookingSeat.releasedAt is null
            order by bookingSeat.seat.id asc
            """)
    List<BookingSeat> findActiveClaimsByBookingId(@Param("bookingId") Long bookingId);

    @Query("""
            select bookingSeat from BookingSeat bookingSeat
            join fetch bookingSeat.booking
            join fetch bookingSeat.seat
            where bookingSeat.seat.id in :seatIds
              and bookingSeat.releasedAt is null
            order by bookingSeat.seat.id asc
            """)
    List<BookingSeat> findActiveClaimsBySeatIds(@Param("seatIds") List<Long> seatIds);
}
