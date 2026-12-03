package com.ticketbooking.api.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record LockRequest(
        @NotNull @Positive Long eventId,
        @NotEmpty @Size(max = 50) List<@NotNull @Positive Long> seatIds
) {

    public LockRequest {
        seatIds = seatIds == null
                ? null
                : Collections.unmodifiableList(new ArrayList<>(seatIds));
    }

    public List<Long> sortedSeatIds() {
        if (seatIds == null) {
            return List.of();
        }
        List<Long> sortedSeatIds = new ArrayList<>(seatIds);
        Collections.sort(sortedSeatIds);
        return sortedSeatIds;
    }
}
