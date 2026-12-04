package com.ticketbooking.inventory;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    List<Seat> findAllByShowIdOrderByIdAsc(Long showId);

    List<Seat> findAllByShowIdAndIdInOrderByIdAsc(Long showId, List<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select s from Seat s
            where s.show.id = :showId and s.id in :seatIds
            order by s.id asc
            """)
    List<Seat> findAllByShowIdAndIdsForUpdate(
            @Param("showId") Long showId,
            @Param("seatIds") List<Long> seatIds
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select s from Seat s
            where s.id in :seatIds
            order by s.id asc
            """)
    List<Seat> findAllByIdsForUpdate(@Param("seatIds") List<Long> seatIds);

    long countByShowIdAndStatus(Long showId, SeatStatus status);
}
