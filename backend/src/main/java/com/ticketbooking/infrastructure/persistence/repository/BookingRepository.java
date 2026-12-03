package com.ticketbooking.infrastructure.persistence.repository;

import com.ticketbooking.domain.model.Booking;
import com.ticketbooking.domain.model.BookingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :bookingId")
    Optional<Booking> findByIdForUpdate(@Param("bookingId") Long bookingId);

    Optional<Booking> findByIdempotencyKey(String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from Booking b
            where b.status = :status and b.lockExpiresAt <= :now
            order by b.id asc
            """)
    List<Booking> findExpiredForUpdate(
            @Param("status") BookingStatus status,
            @Param("now") Instant now
    );
}
