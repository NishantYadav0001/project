package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.BenchmarkStats;
import com.ticketbooking.domain.model.SeatStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AdminBenchmarkServiceImpl implements AdminBenchmarkService {

    private static final long EVENT_ID = 1L;
    private static final int SEAT_COUNT = 50;

    private final JdbcTemplate jdbcTemplate;
    private final SeatUpdatePublisher seatUpdatePublisher;

    public AdminBenchmarkServiceImpl(
            JdbcTemplate jdbcTemplate,
            SeatUpdatePublisher seatUpdatePublisher
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.seatUpdatePublisher = seatUpdatePublisher;
    }

    @Override
    @Transactional
    public BenchmarkStats resetBenchmarkData() {
        jdbcTemplate.update("""
                INSERT INTO events (id, name, created_at)
                VALUES (?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (id) DO NOTHING
                """, EVENT_ID, "Default Event");
        jdbcTemplate.update("""
                UPDATE seats
                SET status = 'AVAILABLE', booking_id = NULL, version = version + 1
                WHERE event_id = ?
                """, EVENT_ID);
        jdbcTemplate.update("DELETE FROM bookings");
        jdbcTemplate.update("""
                INSERT INTO seats (event_id, seat_number, status)
                SELECT ?, 'S' || LPAD(series.seat_number::text, 3, '0'), 'AVAILABLE'
                FROM generate_series(1, ?) AS series(seat_number)
                ON CONFLICT (event_id, seat_number) DO NOTHING
                """, EVENT_ID, SEAT_COUNT);
        seatUpdatePublisher.publishAfterCommit(EVENT_ID, "RESET", List.of());
        return getStats();
    }

    @Override
    @Transactional(readOnly = true)
    public BenchmarkStats getStats() {
        long available = count(SeatStatus.AVAILABLE);
        long locked = count(SeatStatus.LOCKED);
        long booked = count(SeatStatus.BOOKED);
        return new BenchmarkStats(available, locked, booked, available + locked + booked);
    }

    private long count(SeatStatus status) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM seats WHERE event_id = ? AND status = ?",
                Long.class,
                EVENT_ID,
                status.name()
        );
        return count == null ? 0 : count;
    }
}
