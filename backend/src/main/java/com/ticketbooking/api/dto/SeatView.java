package com.ticketbooking.api.dto;

import com.ticketbooking.inventory.SeatStatus;

public record SeatView(
        Long id,
        String seatNumber,
        SeatStatus status
) {
}
