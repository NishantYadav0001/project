package com.ticketbooking.booking;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record ReserveBookingRequest(
        @NotNull @Positive Long showId,
        @NotEmpty @Size(max = 50) List<@NotNull @Positive Long> seatIds,
        @NotBlank @Size(max = 128) String userId
) {

    public ReserveBookingRequest {
        seatIds = seatIds == null
                ? null
                : Collections.unmodifiableList(new ArrayList<>(seatIds));
    }

    public List<Long> sortedSeatIds() {
        if (seatIds == null) {
            return List.of();
        }
        return seatIds.stream().sorted().toList();
    }

    public ReserveBookingRequest normalized() {
        return new ReserveBookingRequest(showId, sortedSeatIds(), userId);
    }
}
