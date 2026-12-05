package com.ticketbooking.config;

import com.ticketbooking.common.LockStrategyType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.redisson.api.RStream;
import org.redisson.api.RedissonClient;
import org.redisson.api.stream.StreamAddArgs;
import org.redisson.client.codec.StringCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Component
public class BookingTelemetryFilter extends OncePerRequestFilter {

    private static final Logger LOGGER = LoggerFactory.getLogger(BookingTelemetryFilter.class);
    private static final String STREAM_KEY = "telemetry:requests";
    private final RedissonClient redissonClient;
    private final DecisionStrategyProvider decisionStrategyProvider;
    private final LockStrategyType defaultStrategy;

    public BookingTelemetryFilter(
            RedissonClient redissonClient,
            DecisionStrategyProvider decisionStrategyProvider,
            @Value("${app.booking.default-lock-strategy:REDIS}") LockStrategyType defaultStrategy
    ) {
        this.redissonClient = redissonClient;
        this.decisionStrategyProvider = decisionStrategyProvider;
        this.defaultStrategy = defaultStrategy;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!path.startsWith("/api/bookings/")) {
            filterChain.doFilter(request, response);
            return;
        }

        long startedAt = System.nanoTime();
        try {
            filterChain.doFilter(request, response);
        } finally {
            long elapsedMillis = Math.max(0L, (System.nanoTime() - startedAt) / 1_000_000L);
            publish(request, response, path, elapsedMillis);
        }
    }

    private void publish(
            HttpServletRequest request,
            HttpServletResponse response,
            String path,
            long elapsedMillis
    ) {
        try {
            LockStrategyType strategy = requestStrategy(request);
            Map<String, String> fields = new HashMap<>();
            fields.put("timestamp_epoch_ms", Long.toString(System.currentTimeMillis()));
            fields.put("instance", request.getServerName() == null ? "" : request.getServerName());
            fields.put("path", path);
            fields.put("strategy", strategy.name());
            fields.put("status", Integer.toString(response.getStatus()));
            fields.put("latency_ms", Long.toString(elapsedMillis));
            Object seatIdsAttr = request.getAttribute("telemetry.seatIds");
            if (seatIdsAttr != null) {
                fields.put("seat_ids", seatIdsAttr.toString());
            }
            RStream<String, String> stream =
                    redissonClient.getStream(STREAM_KEY, StringCodec.INSTANCE);
            stream.add(StreamAddArgs.entries(fields));
        } catch (RuntimeException error) {
            // Telemetry must not change the result of a booking request.
            LOGGER.warn("Could not publish booking telemetry to Redis stream", error);
        }
    }

    private LockStrategyType requestStrategy(HttpServletRequest request) {
        Object attr = request.getAttribute("telemetry.strategy");
        if (attr != null) {
            try {
                return LockStrategyType.valueOf(attr.toString());
            } catch (IllegalArgumentException ignored) {
                // Fall through to header/decision lookup.
            }
        }
        String requested = request.getHeader("X-Lock-Strategy");
        if (requested != null && !requested.isBlank()) {
            try {
                return LockStrategyType.valueOf(requested.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // The controller reports invalid values; keep telemetry on the safe default.
            }
        }
        return decisionStrategyProvider.selectedStrategy(defaultStrategy);
    }

}
