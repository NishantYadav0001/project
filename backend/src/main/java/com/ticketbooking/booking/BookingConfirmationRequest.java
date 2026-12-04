package com.ticketbooking.booking;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record BookingConfirmationRequest(
        @NotBlank @Size(max = 128) String userId,
        @PositiveOrZero Long simulateDelayMs,
        boolean simulateFailure
) {
}
