package com.ticketbooking.api.controller;

import com.ticketbooking.api.dto.BookingConfirmationResponse;
import com.ticketbooking.api.dto.ConfirmBookingRequest;
import com.ticketbooking.api.dto.LockRequest;
import com.ticketbooking.api.dto.LockResponse;
import com.ticketbooking.application.service.BookingConfirmationService;
import com.ticketbooking.application.strategy.BookingStrategyFactory;
import com.ticketbooking.domain.model.LockStrategyType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingStrategyFactory strategyFactory;
    private final BookingConfirmationService bookingConfirmationService;

    public BookingController(
            BookingStrategyFactory strategyFactory,
            BookingConfirmationService bookingConfirmationService
    ) {
        this.strategyFactory = strategyFactory;
        this.bookingConfirmationService = bookingConfirmationService;
    }

    @PostMapping("/lock")
    public LockResponse lockSeats(
            @RequestParam LockStrategyType strategy,
            @Valid @RequestBody LockRequest request
    ) {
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
}
