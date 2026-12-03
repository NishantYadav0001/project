package com.ticketbooking.api.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.UUID;

public record ConfirmBookingRequest(
        @NotNull @Positive Long bookingId,
        @NotNull UUID lockToken
) {
}
