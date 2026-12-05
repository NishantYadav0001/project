package com.ticketbooking.infrastructure.seeding;

import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.beans.factory.annotation.Value;

@Component
public class DataSeeder implements CommandLineRunner {

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final int seatCount;

    public DataSeeder(
            JdbcTemplate jdbcTemplate,
            TransactionTemplate transactionTemplate,
            @Value("${app.seat-count:50}") int seatCount
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.seatCount = seatCount;
    }

    @Override
    public void run(String... args) {
        transactionTemplate.executeWithoutResult(status -> {
            jdbcTemplate.update("""
                    INSERT INTO events (id, name, venue, created_at)
                    VALUES (1, ?, ?, CURRENT_TIMESTAMP)
                    ON CONFLICT (id) DO NOTHING
                    """, "Default Event", "Main Auditorium");

            jdbcTemplate.queryForObject("""
                    SELECT setval(
                        pg_get_serial_sequence('events', 'id'),
                        (SELECT GREATEST(COALESCE(MAX(id), 1), 1) FROM events)
                    )
                    """, Long.class);

            jdbcTemplate.update("""
                    INSERT INTO shows (id, event_id, start_time, screen_name)
                    VALUES (1, 1, CURRENT_TIMESTAMP, 'Main Auditorium')
                    ON CONFLICT (id) DO NOTHING
                    """);

            jdbcTemplate.queryForObject("""
                    SELECT setval(
                        pg_get_serial_sequence('shows', 'id'),
                        (SELECT GREATEST(COALESCE(MAX(id), 1), 1) FROM shows)
                    )
                    """, Long.class);

            jdbcTemplate.update("""
                    INSERT INTO seats (show_id, seat_number, status)
                    SELECT 1, 'S' || LPAD(series.seat_number::text, 5, '0'), 'AVAILABLE'
                    FROM generate_series(1, ?) AS series(seat_number)
                    ON CONFLICT (show_id, seat_number) DO NOTHING
                    """, seatCount);
        });
    }
}
