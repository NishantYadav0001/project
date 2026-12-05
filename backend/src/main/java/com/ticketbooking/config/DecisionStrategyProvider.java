package com.ticketbooking.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ticketbooking.common.LockStrategyType;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

@Component
public class DecisionStrategyProvider {

    private static final String DECISION_KEY = "beslutning";
    private static final Duration CACHE_TTL = Duration.ofMillis(250);
    private static final Duration MAX_DECISION_AGE = Duration.ofSeconds(3);
    private static final Set<LockStrategyType> ALLOWED_STRATEGIES = EnumSet.of(
            LockStrategyType.OPTIMISTIC,
            LockStrategyType.PESSIMISTIC,
            LockStrategyType.CONSTRAINT,
            LockStrategyType.REDIS,
            LockStrategyType.QUEUE_SERIALIZED
    );

    private final RedissonClient redissonClient;
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private volatile LockStrategyType cachedStrategy = LockStrategyType.CONSTRAINT;
    private volatile Instant cachedDecisionTime = Instant.EPOCH;
    private volatile Instant lastReadTime = Instant.EPOCH;

    public DecisionStrategyProvider(
            RedissonClient redissonClient,
            ObjectMapper objectMapper,
            @Value("${app.booking.selector.enabled:false}") boolean enabled
    ) {
        this.redissonClient = redissonClient;
        this.objectMapper = objectMapper;
        this.enabled = enabled;
    }

    public LockStrategyType selectedStrategy(LockStrategyType configuredDefault) {
        if (!enabled) {
            return configuredDefault;
        }

        Instant now = Instant.now();
        if (Duration.between(lastReadTime, now).compareTo(CACHE_TTL) >= 0) {
            lastReadTime = now;
            refreshFromRedis();
        }
        if (Duration.between(cachedDecisionTime, now).compareTo(MAX_DECISION_AGE) > 0) {
            return LockStrategyType.CONSTRAINT;
        }
        return cachedStrategy;
    }

    private void refreshFromRedis() {
        try {
            RBucket<String> bucket = redissonClient.getBucket(DECISION_KEY, StringCodec.INSTANCE);
            String value = bucket.get();
            if (value == null || value.isBlank()) {
                return;
            }

            JsonNode decision = objectMapper.readTree(value);
            String strategyName = decision.path("strategy").asText("");
            double updatedAt = decision.path("updated_at_epoch_s").asDouble(0.0);
            LockStrategyType candidate = LockStrategyType.valueOf(strategyName);
            Instant publishedAt = Instant.ofEpochMilli((long) (updatedAt * 1000));
            if (ALLOWED_STRATEGIES.contains(candidate)
                    && !publishedAt.isAfter(Instant.now())
                    && Duration.between(publishedAt, Instant.now()).compareTo(MAX_DECISION_AGE) <= 0) {
                cachedStrategy = candidate;
                cachedDecisionTime = publishedAt;
            }
        } catch (Exception ignored) {
            // Redis is an optional control plane; the cached decision expires to safe S4.
        }
    }
}
