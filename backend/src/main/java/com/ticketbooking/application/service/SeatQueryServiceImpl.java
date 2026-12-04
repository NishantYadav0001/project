package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.SeatView;
import com.ticketbooking.event.EventRepository;
import com.ticketbooking.event.ShowRepository;
import com.ticketbooking.inventory.SeatRepository;
import com.ticketbooking.domain.exception.EventNotFoundException;
import com.ticketbooking.domain.exception.ShowNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SeatQueryServiceImpl implements SeatQueryService {

    private final EventRepository eventRepository;
    private final ShowRepository showRepository;
    private final SeatRepository seatRepository;

    public SeatQueryServiceImpl(
            EventRepository eventRepository,
            ShowRepository showRepository,
            SeatRepository seatRepository
    ) {
        this.eventRepository = eventRepository;
        this.showRepository = showRepository;
        this.seatRepository = seatRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SeatView> getSeats(Long eventId) {
        if (!eventRepository.existsById(eventId)) {
            throw new EventNotFoundException("Event " + eventId + " was not found.");
        }
        Long showId = showRepository.findFirstByEventIdOrderByIdAsc(eventId)
                .orElseThrow(() -> new EventNotFoundException(
                        "Event " + eventId + " has no scheduled show."
                ))
                .getId();
        return seatRepository.findAllByShowIdOrderByIdAsc(showId).stream()
                .map(seat -> new SeatView(
                        seat.getId(),
                        seat.getSeatNumber(),
                        seat.getStatus()
                ))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SeatView> getSeatsForShow(Long showId) {
        if (!showRepository.existsById(showId)) {
            throw new ShowNotFoundException("Show " + showId + " was not found.");
        }
        return seatRepository.findAllByShowIdOrderByIdAsc(showId).stream()
                .map(seat -> new SeatView(
                        seat.getId(),
                        seat.getSeatNumber(),
                        seat.getStatus()
                ))
                .toList();
    }
}
