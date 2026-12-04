package com.ticketbooking.application.service;

import com.ticketbooking.notification.SeatStateChangedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Component
public class SeatUpdatePublisher {

    private final ApplicationEventPublisher eventPublisher;

    public SeatUpdatePublisher(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    public void publishAfterCommit(Long eventId, String action, List<Long> seatIds) {
        SeatStateChangedEvent event = new SeatStateChangedEvent(
                eventId,
                action,
                seatIds == null ? List.of() : List.copyOf(seatIds),
                Instant.now()
        );
        eventPublisher.publishEvent(event);
    }
}
