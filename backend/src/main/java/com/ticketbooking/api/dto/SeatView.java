package com.ticketbooking.api.dto;

import com.ticketbooking.domain.model.SeatStatus;

public record SeatView(
        Long id,
        String seatNumber,
        SeatStatus status
) {
}
