package com.ticketbooking.api.controller;

import com.ticketbooking.booking.BookingConfirmationRequest;
import com.ticketbooking.booking.BookingLifecycleService;
import com.ticketbooking.booking.BookingOperationResponse;
import com.ticketbooking.booking.BookingReleaseRequest;
import com.ticketbooking.booking.BookingReservationResponse;
import com.ticketbooking.booking.BookingReservationService;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.api.dto.BookingConfirmationResponse;
import com.ticketbooking.api.dto.ConfirmBookingRequest;
import com.ticketbooking.api.dto.LockRequest;
import com.ticketbooking.api.dto.LockResponse;
import com.ticketbooking.application.service.BookingConfirmationService;
import com.ticketbooking.application.strategy.BookingStrategyFactory;
import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.LockStrategyType;
import com.ticketbooking.config.DecisionStrategyProvider;
import com.ticketbooking.domain.exception.InvalidBookingRequestException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Locale;
import java.util.stream.Collectors;

@Validated
@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingStrategyFactory strategyFactory;
    private final BookingConfirmationService bookingConfirmationService;
    private final BookingReservationService bookingReservationService;
    private final BookingLifecycleService bookingLifecycleService;
    private final LockStrategyType defaultStrategy;
    private final boolean experimentMode;
    private final DecisionStrategyProvider decisionStrategyProvider;

    @Autowired
    public BookingController(
            BookingStrategyFactory strategyFactory,
            BookingConfirmationService bookingConfirmationService,
            BookingReservationService bookingReservationService,
            BookingLifecycleService bookingLifecycleService,
            DecisionStrategyProvider decisionStrategyProvider,
            @Value("${app.booking.default-lock-strategy:OPTIMISTIC}")
            LockStrategyType defaultStrategy,
            @Value("${app.experiment.mode:false}")
            boolean experimentMode
    ) {
        this.strategyFactory = strategyFactory;
        this.bookingConfirmationService = bookingConfirmationService;
        this.bookingReservationService = bookingReservationService;
        this.bookingLifecycleService = bookingLifecycleService;
        this.decisionStrategyProvider = decisionStrategyProvider;
        this.defaultStrategy = defaultStrategy;
        this.experimentMode = experimentMode;
    }

    public BookingController(
            BookingStrategyFactory strategyFactory,
            BookingConfirmationService bookingConfirmationService,
            BookingReservationService bookingReservationService,
            BookingLifecycleService bookingLifecycleService,
            LockStrategyType defaultStrategy,
            boolean experimentMode
    ) {
        this(
                strategyFactory,
                bookingConfirmationService,
                bookingReservationService,
                bookingLifecycleService,
                null,
                defaultStrategy,
                experimentMode
        );
    }

    @PostMapping("/reserve")
    public ResponseEntity<BookingReservationResponse> reserveSeats(
            @Valid @RequestBody ReserveBookingRequest request,
            @RequestHeader("Idempotency-Key")
            @NotBlank
            @Size(max = 128)
            String idempotencyKey,
            @RequestHeader(name = "X-Lock-Strategy", required = false)
            String requestedStrategy
    ) {
        LockStrategyType strategy = resolveStrategy(requestedStrategy);
        recordTelemetryAttributes(request, strategy);
        IdempotencyResult<BookingReservationResponse> result =
                bookingReservationService.reserve(request, idempotencyKey, strategy);
        return ResponseEntity.status(result.responseStatus()).body(result.responseBody());
    }

    private void recordTelemetryAttributes(
            ReserveBookingRequest request,
            LockStrategyType strategy
    ) {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            var httpRequest = servletAttributes.getRequest();
            httpRequest.setAttribute("telemetry.strategy", strategy.name());
            if (request.seatIds() != null && !request.seatIds().isEmpty()) {
                String joined = request.seatIds().stream()
                        .map(String::valueOf)
                        .collect(Collectors.joining(","));
                httpRequest.setAttribute("telemetry.seatIds", joined);
            }
        }
    }

    @PostMapping("/lock")
    public LockResponse lockSeats(
            @RequestParam LockStrategyType strategy,
            @Valid @RequestBody LockRequest request
    ) {
        requireSafeExperimentMode(strategy);
        return strategyFactory.getStrategy(strategy).acquireLock(request);
    }

    @PostMapping("/confirm")
    public BookingConfirmationResponse confirmBooking(
            @Valid @RequestBody ConfirmBookingRequest request,
            @RequestHeader("Idempotency-Key")
            @NotBlank
            @Size(max = 128)
            String idempotencyKey
    ) {
        return bookingConfirmationService.confirmBooking(request, idempotencyKey);
    }

    @PostMapping("/{bookingId}/confirm")
    public ResponseEntity<BookingOperationResponse> confirmReservedBooking(
            @PathVariable Long bookingId,
            @Valid @RequestBody BookingConfirmationRequest request,
            @RequestHeader("Idempotency-Key")
            @NotBlank
            @Size(max = 128)
            String idempotencyKey
    ) {
        IdempotencyResult<BookingOperationResponse> result =
                bookingLifecycleService.confirm(bookingId, request, idempotencyKey);
        return ResponseEntity.status(result.responseStatus()).body(result.responseBody());
    }

    @PostMapping("/{bookingId}/release")
    public BookingOperationResponse releaseBooking(
            @PathVariable Long bookingId,
            @Valid @RequestBody BookingReleaseRequest request
    ) {
        return bookingLifecycleService.release(bookingId, request.userId());
    }

    private LockStrategyType resolveStrategy(String requestedStrategy) {
        if (requestedStrategy == null || requestedStrategy.isBlank()) {
            LockStrategyType strategy = decisionStrategyProvider == null
                    ? defaultStrategy
                    : decisionStrategyProvider.selectedStrategy(defaultStrategy);
            requireSafeExperimentMode(strategy);
            return strategy;
        }
        try {
            LockStrategyType strategy = LockStrategyType.valueOf(
                    requestedStrategy.trim().toUpperCase(Locale.ROOT)
            );
            requireSafeExperimentMode(strategy);
            return strategy;
        } catch (IllegalArgumentException exception) {
            throw new InvalidBookingRequestException(
                    "X-Lock-Strategy must be NAIVE, JVM_LOCAL, OPTIMISTIC, PESSIMISTIC, CONSTRAINT, REDIS, REDIS_NO_BACKSTOP, or QUEUE_SERIALIZED."
            );
        }
    }

    private void requireSafeExperimentMode(LockStrategyType strategy) {
        if (!experimentMode
                && (strategy == LockStrategyType.NAIVE
                || strategy == LockStrategyType.JVM_LOCAL
                || strategy == LockStrategyType.REDIS_NO_BACKSTOP)) {
            throw new InvalidBookingRequestException(
                    strategy + " is experimental and requires EXPERIMENT_MODE=true."
            );
        }
    }
}
