package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.BenchmarkStats;
import com.ticketbooking.inventory.SeatStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class AdminBenchmarkServiceImpl implements AdminBenchmarkService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AdminBenchmarkServiceImpl.class);
    private static final long EVENT_ID = 1L;
    private final JdbcTemplate jdbcTemplate;
    private final SeatUpdatePublisher seatUpdatePublisher;
    private final boolean experimentMode;
    private final int defaultSeatCount;

    public AdminBenchmarkServiceImpl(
            JdbcTemplate jdbcTemplate,
            SeatUpdatePublisher seatUpdatePublisher,
            @Value("${app.experiment.mode:false}") boolean experimentMode,
            @Value("${app.seat-count:50}") int defaultSeatCount
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.seatUpdatePublisher = seatUpdatePublisher;
        this.experimentMode = experimentMode;
        this.defaultSeatCount = defaultSeatCount;
    }

    @Override
    @Transactional
    public BenchmarkStats resetBenchmarkData() {
        return resetBenchmarkData(defaultSeatCount, 0L);
    }

    @Override
    @Transactional
    public BenchmarkStats resetBenchmarkData(int seats, long seed) {
        if (seats < 1 || seats > 10000) {
            throw new IllegalArgumentException("Seat count must be between 1 and 10000.");
        }
        jdbcTemplate.update("""
                INSERT INTO events (id, name, venue, created_at)
                VALUES (?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (id) DO NOTHING
                """, EVENT_ID, "Default Event", "Main Auditorium");
        jdbcTemplate.update("""
                INSERT INTO shows (id, event_id, start_time, screen_name)
                VALUES (?, ?, CURRENT_TIMESTAMP, 'Main Auditorium')
                ON CONFLICT (id) DO NOTHING
                """, EVENT_ID, EVENT_ID);
        jdbcTemplate.update("""
                CREATE TABLE IF NOT EXISTS experiment_config (
                    show_id BIGINT PRIMARY KEY,
                    seat_count INTEGER NOT NULL,
                    seed BIGINT NOT NULL,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbcTemplate.update("""
                INSERT INTO experiment_config (show_id, seat_count, seed)
                VALUES (?, ?, ?)
                ON CONFLICT (show_id) DO UPDATE
                SET seat_count = EXCLUDED.seat_count,
                    seed = EXCLUDED.seed,
                    updated_at = CURRENT_TIMESTAMP
                """, EVENT_ID, seats, seed);
        jdbcTemplate.update("""
                UPDATE seats
                SET status = 'AVAILABLE', locked_by = NULL,
                    hold_expires_at = NULL, version = version + 1
                WHERE show_id = ?
                """, EVENT_ID);
        jdbcTemplate.update("DELETE FROM booking_seats");
        jdbcTemplate.update("DELETE FROM bookings");
        jdbcTemplate.update("DELETE FROM idempotency_keys");
        jdbcTemplate.update("DELETE FROM seats WHERE show_id = ?", EVENT_ID);
        jdbcTemplate.update("""
                INSERT INTO seats (show_id, seat_number, status)
                SELECT ?, 'S' || LPAD(series.seat_number::text, 3, '0'), 'AVAILABLE'
                FROM generate_series(1, ?) AS series(seat_number)
                ON CONFLICT (show_id, seat_number) DO NOTHING
                """, EVENT_ID, seats);
        jdbcTemplate.update("UPDATE shows SET start_time = start_time WHERE id = ?", EVENT_ID);
        seatUpdatePublisher.publishAfterCommit(EVENT_ID, "RESET", List.of());
        return getStats();
    }

    @Override
    @Transactional
    public boolean setUniqueIndexEnabled(boolean enabled) {
        if (!experimentMode) {
            return false;
        }
        if (enabled) {
            jdbcTemplate.execute("""
                    CREATE UNIQUE INDEX IF NOT EXISTS uq_booking_seats_active_claim
                    ON booking_seats (seat_id)
                    WHERE released_at IS NULL
                    """);
        } else {
            LOGGER.error(
                    "==============================================================\n"
                    + "EXPERIMENT MODE: DROPPING uq_booking_seats_active_claim.\n"
                    + "DOUBLE BOOKINGS ARE EXPECTED AND WILL BE AUDITED.\n"
                    + "=============================================================="
            );
            jdbcTemplate.execute("DROP INDEX IF EXISTS uq_booking_seats_active_claim");
        }
        return true;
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
                "SELECT COUNT(*) FROM seats WHERE show_id = ? AND status = ?",
                Long.class,
                EVENT_ID,
                status.name()
        );
        return count == null ? 0 : count;
    }
}
