package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.SeatView;

import java.util.List;

public interface SeatQueryService {

    List<SeatView> getSeats(Long eventId);

    List<SeatView> getSeatsForShow(Long showId);
}
