package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.SeatView;
import com.ticketbooking.domain.exception.EventNotFoundException;
import com.ticketbooking.infrastructure.persistence.repository.EventRepository;
import com.ticketbooking.infrastructure.persistence.repository.SeatRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SeatQueryServiceImpl implements SeatQueryService {

    private final EventRepository eventRepository;
    private final SeatRepository seatRepository;

    public SeatQueryServiceImpl(
            EventRepository eventRepository,
            SeatRepository seatRepository
    ) {
        this.eventRepository = eventRepository;
        this.seatRepository = seatRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SeatView> getSeats(Long eventId) {
        if (!eventRepository.existsById(eventId)) {
            throw new EventNotFoundException("Event " + eventId + " was not found.");
        }
        return seatRepository.findAllByEventIdOrderByIdAsc(eventId).stream()
                .map(seat -> new SeatView(
                        seat.getId(),
                        seat.getSeatNumber(),
                        seat.getStatus()
                ))
                .toList();
    }
}
