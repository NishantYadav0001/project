package com.ticketbooking.api.controller;

import com.ticketbooking.api.dto.SeatView;
import com.ticketbooking.application.service.SeatQueryService;
import jakarta.validation.constraints.Positive;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Validated
@RestController
@RequestMapping("/api/events")
public class SeatController {

    private final SeatQueryService seatQueryService;

    public SeatController(SeatQueryService seatQueryService) {
        this.seatQueryService = seatQueryService;
    }

    @GetMapping("/{eventId}/seats")
    public List<SeatView> getSeats(@PathVariable @Positive Long eventId) {
        return seatQueryService.getSeats(eventId);
    }
}
