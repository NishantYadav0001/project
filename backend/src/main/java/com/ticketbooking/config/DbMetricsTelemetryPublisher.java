package com.ticketbooking.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "app.booking.selector.enabled", havingValue = "true")
public class DbMetricsTelemetryPublisher {

    private static final Logger LOGGER = LoggerFactory.getLogger(DbMetricsTelemetryPublisher.class);
    private static final String DB_METRICS_KEY = "telemetry:db_metrics";
    private static final Duration METRICS_TTL = Duration.ofSeconds(10);

    private final JdbcTemplate jdbcTemplate;
    private final RedissonClient redissonClient;
    private final ObjectMapper objectMapper;

    public DbMetricsTelemetryPublisher(
            JdbcTemplate jdbcTemplate,
            RedissonClient redissonClient,
            ObjectMapper objectMapper
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.redissonClient = redissonClient;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedRate = 1000)
    public void publishSnapshot() {
        try {
            Double availableFraction = jdbcTemplate.queryForObject("""
                    SELECT COALESCE(
                        COUNT(*) FILTER (WHERE status = 'AVAILABLE')::double precision
                        / NULLIF(COUNT(*), 0),
                        1.0
                    )
                    FROM seats
                    """, Double.class);
            Long lockWaits = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*)
                    FROM pg_stat_activity
                    WHERE datname = current_database()
                      AND state = 'active'
                      AND wait_event_type = 'Lock'
                    """, Long.class);
            Map<String, Object> payload = Map.of(
                    "available_fraction", availableFraction == null ? 1.0 : availableFraction,
                    "db_lock_waits", lockWaits == null ? 0L : lockWaits,
                    "updated_at_epoch_s", System.currentTimeMillis() / 1000.0
            );
            RBucket<String> bucket = redissonClient.getBucket(DB_METRICS_KEY, StringCodec.INSTANCE);
            bucket.set(objectMapper.writeValueAsString(payload), METRICS_TTL);
        } catch (Exception exception) {
            LOGGER.debug("Skipping DB metrics telemetry snapshot: {}", exception.getMessage());
        }
    }
}
