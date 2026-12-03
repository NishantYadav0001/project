package com.ticketbooking.infrastructure.persistence.repository;

import com.ticketbooking.domain.model.Seat;
import com.ticketbooking.domain.model.SeatStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    List<Seat> findAllByEventIdOrderByIdAsc(Long eventId);

    List<Seat> findAllByEventIdAndIdInOrderByIdAsc(Long eventId, List<Long> ids);

    List<Seat> findAllByBookingIdOrderByIdAsc(Long bookingId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select s from Seat s
            where s.event.id = :eventId and s.id in :seatIds
            order by s.id asc
            """)
    List<Seat> findAllByEventIdAndIdsForUpdate(
            @Param("eventId") Long eventId,
            @Param("seatIds") List<Long> seatIds
    );

    long countByEventIdAndStatus(Long eventId, SeatStatus status);
}
