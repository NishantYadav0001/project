package com.ticketbooking.inventory;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ticketbooking.booking.BookingReservationResponse;
import com.ticketbooking.booking.BookingReservationTransaction;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.domain.exception.EventNotFoundException;
import com.ticketbooking.domain.exception.IdempotencyConflictException;
import com.ticketbooking.domain.exception.InvalidBookingRequestException;
import com.ticketbooking.domain.exception.LockAcquisitionInterruptedException;
import com.ticketbooking.domain.exception.SeatAlreadyBookedException;
import com.ticketbooking.domain.exception.SeatAlreadyLockedException;
import com.ticketbooking.domain.exception.SeatNotFoundException;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.apache.kafka.clients.admin.NewTopic;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class QueueSerializedCoordinator {

    private final String instanceId = UUID.randomUUID().toString();
    private final String replyChannel = "s6:replies:" + instanceId;
    private final Map<String, CompletableFuture<QueueAllocationReply>> pendingReplies =
            new ConcurrentHashMap<>();
    private final Map<Long, Object> localShowLocks = new ConcurrentHashMap<>();

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final RedissonClient redissonClient;
    private final ObjectMapper objectMapper;
    private final BookingReservationTransaction reservationTransaction;
    private final boolean kafkaEnabled;
    private final String topic;
    private final Semaphore waitingRoom;
    private final Duration admitTimeout;
    private final Duration executionTimeout;
    private volatile int topicListenerId = -1;

    public QueueSerializedCoordinator(
            KafkaTemplate<String, String> kafkaTemplate,
            RedissonClient redissonClient,
            ObjectMapper objectMapper,
            BookingReservationTransaction reservationTransaction,
            @Value("${app.locking.s6.kafka-enabled:false}") boolean kafkaEnabled,
            @Value("${app.locking.s6.topic:seat-allocations}") String topic,
            @Value("${app.locking.s6.waiting-room-permits:256}") int waitingRoomPermits,
            @Value("${app.locking.s6.admit-timeout:PT5S}") Duration admitTimeout,
            @Value("${app.locking.s6.execution-timeout:PT10S}") Duration executionTimeout
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.redissonClient = redissonClient;
        this.objectMapper = objectMapper;
        this.reservationTransaction = reservationTransaction;
        this.kafkaEnabled = kafkaEnabled;
        this.topic = topic;
        this.waitingRoom = new Semaphore(Math.max(1, waitingRoomPermits), true);
        this.admitTimeout = admitTimeout;
        this.executionTimeout = executionTimeout;
    }

    @PostConstruct
    void subscribeReplies() {
        if (!kafkaEnabled) {
            return;
        }
        RTopic replyTopic = redissonClient.getTopic(replyChannel, StringCodec.INSTANCE);
        topicListenerId = replyTopic.addListener(String.class, (channel, message) -> {
            try {
                QueueAllocationReply reply = objectMapper.readValue(message, QueueAllocationReply.class);
                CompletableFuture<QueueAllocationReply> future =
                        pendingReplies.remove(reply.correlationId());
                if (future != null) {
                    future.complete(reply);
                }
            } catch (Exception ignored) {
                // Malformed replies expire via executionTimeout.
            }
        });
    }

    @PreDestroy
    void unsubscribeReplies() {
        if (topicListenerId >= 0) {
            try {
                redissonClient.getTopic(replyChannel, StringCodec.INSTANCE)
                        .removeListener(topicListenerId);
            } catch (Exception ignored) {
                // Ignore shutdown cleanup issues.
            }
        }
    }

    public IdempotencyResult<BookingReservationResponse> submit(
            ReserveBookingRequest request,
            String idempotencyKey
    ) {
        boolean admitted;
        try {
            admitted = waitingRoom.tryAcquire(admitTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new LockAcquisitionInterruptedException(
                    "Interrupted while waiting in S6 virtual waiting room.", exception
            );
        }
        if (!admitted) {
            throw new SeatAlreadyLockedException(
                    "S6 virtual waiting room is full; please retry."
            );
        }

        try {
            if (!kafkaEnabled) {
                // Local in-JVM fallback when Kafka is disabled (e.g., unit/non-Docker runs):
                // serialize per showId with the same CONSTRAINT transaction semantics.
                Object showLock = localShowLocks.computeIfAbsent(
                        request.showId(), ignored -> new Object()
                );
                synchronized (showLock) {
                    return executeTransaction(request, idempotencyKey);
                }
            }

            String correlationId = UUID.randomUUID().toString();
            CompletableFuture<QueueAllocationReply> future = new CompletableFuture<>();
            pendingReplies.put(correlationId, future);
            try {
                QueueAllocationCommand command = new QueueAllocationCommand(
                        correlationId,
                        replyChannel,
                        request.showId(),
                        request.sortedSeatIds(),
                        request.userId(),
                        idempotencyKey
                );
                String payload = objectMapper.writeValueAsString(command);
                kafkaTemplate.send(topic, String.valueOf(request.showId()), payload)
                        .get(admitTimeout.toMillis(), TimeUnit.MILLISECONDS);
                QueueAllocationReply reply =
                        future.get(executionTimeout.toMillis(), TimeUnit.MILLISECONDS);
                return unwrapReply(reply);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new LockAcquisitionInterruptedException(
                        "Interrupted while awaiting S6 Kafka allocation.", exception
                );
            } catch (TimeoutException exception) {
                throw new SeatAlreadyLockedException(
                        "S6 allocation timed out in queue; please retry."
                );
            } catch (ExecutionException | JsonProcessingException exception) {
                throw new IllegalStateException(
                        "S6 Kafka queue allocation failed.", exception
                );
            } finally {
                pendingReplies.remove(correlationId);
            }
        } finally {
            waitingRoom.release();
        }
    }

    @KafkaListener(
            topics = "${app.locking.s6.topic:seat-allocations}",
            groupId = "ticket-booking-s6-writers",
            autoStartup = "${app.locking.s6.kafka-enabled:false}"
    )
    public void consumeAllocationCommand(String message) {
        QueueAllocationCommand command;
        try {
            command = objectMapper.readValue(message, QueueAllocationCommand.class);
        } catch (JsonProcessingException exception) {
            return;
        }

        QueueAllocationReply reply = processCommand(command);
        CompletableFuture<QueueAllocationReply> localFuture =
                pendingReplies.remove(reply.correlationId());
        if (localFuture != null) {
            localFuture.complete(reply);
            return;
        }
        try {
            String encoded = objectMapper.writeValueAsString(reply);
            redissonClient.getTopic(command.replyChannel(), StringCodec.INSTANCE)
                    .publish(encoded);
        } catch (Exception ignored) {
            // Caller will time out cleanly if unreachable.
        }
    }

    private QueueAllocationReply processCommand(QueueAllocationCommand command) {
        try {
            ReserveBookingRequest request = new ReserveBookingRequest(
                    command.showId(),
                    command.seatIds(),
                    command.userId()
            );
            IdempotencyResult<BookingReservationResponse> result =
                    executeTransaction(request, command.idempotencyKey());
            return new QueueAllocationReply(
                    command.correlationId(),
                    result.responseStatus(),
                    result.responseBody(),
                    null,
                    null
            );
        } catch (RuntimeException exception) {
            return new QueueAllocationReply(
                    command.correlationId(),
                    0,
                    null,
                    exception.getClass().getSimpleName(),
                    exception.getMessage()
            );
        }
    }

    private IdempotencyResult<BookingReservationResponse> executeTransaction(
            ReserveBookingRequest request,
            String idempotencyKey
    ) {
        try {
            return reservationTransaction.reserve(
                    request.normalized(),
                    idempotencyKey,
                    LockAcquisitionMode.CONSTRAINT
            );
        } catch (DataIntegrityViolationException exception) {
            throw new SeatAlreadyLockedException(
                    "One or more requested seats are already claimed.",
                    exception
            );
        }
    }

    private IdempotencyResult<BookingReservationResponse> unwrapReply(QueueAllocationReply reply) {
        if (reply.errorType() == null) {
            return new IdempotencyResult<>(reply.responseStatus(), reply.responseBody());
        }
        String msg = reply.errorMessage() == null ? "Queue allocation rejected." : reply.errorMessage();
        switch (reply.errorType()) {
            case "SeatAlreadyBookedException":
                throw new SeatAlreadyBookedException(msg);
            case "SeatAlreadyLockedException":
                throw new SeatAlreadyLockedException(msg);
            case "IdempotencyConflictException":
                throw new IdempotencyConflictException(msg);
            case "InvalidBookingRequestException":
                throw new InvalidBookingRequestException(msg);
            case "EventNotFoundException":
                throw new EventNotFoundException(msg);
            case "SeatNotFoundException":
                throw new SeatNotFoundException(msg);
            default:
                throw new SeatAlreadyLockedException(msg);
        }
    }

    @Configuration
    @ConditionalOnProperty(name = "app.locking.s6.kafka-enabled", havingValue = "true")
    static class KafkaTopicConfiguration {
        @Bean
        NewTopic seatAllocationsTopic(
                @Value("${app.locking.s6.topic:seat-allocations}") String topic,
                @Value("${app.locking.s6.partitions:8}") int partitions
        ) {
            return TopicBuilder.name(topic)
                    .partitions(Math.max(1, partitions))
                    .replicas(1)
                    .build();
        }
    }
}
