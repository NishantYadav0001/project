package com.ticketbooking.api.controller;

import com.ticketbooking.api.dto.SeatView;
import com.ticketbooking.application.service.SeatQueryService;
import com.ticketbooking.application.service.SeatStreamService;
import jakarta.validation.constraints.Positive;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@Validated
@RestController
@RequestMapping("/api/events")
public class SeatController {

    private final SeatQueryService seatQueryService;
    private final SeatStreamService seatStreamService;

    public SeatController(
            SeatQueryService seatQueryService,
            SeatStreamService seatStreamService
    ) {
        this.seatQueryService = seatQueryService;
        this.seatStreamService = seatStreamService;
    }

    @GetMapping("/{eventId}/seats")
    public List<SeatView> getSeats(@PathVariable @Positive Long eventId) {
        return seatQueryService.getSeats(eventId);
    }

    @GetMapping(value = "/{eventId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamSeats(@PathVariable @Positive Long eventId) {
        return seatStreamService.subscribe(eventId);
    }
}
