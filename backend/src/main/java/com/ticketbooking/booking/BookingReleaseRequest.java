package com.ticketbooking.booking;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BookingReleaseRequest(
        @NotBlank @Size(max = 128) String userId
) {
}
