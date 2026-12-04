package com.ticketbooking.notification;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Component
public class BookingConfirmedEventPublisher {

    private final ApplicationEventPublisher eventPublisher;

    public BookingConfirmedEventPublisher(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    public void publish(Long bookingId, Long eventId, List<Long> seatIds, Instant confirmedAt) {
        eventPublisher.publishEvent(new BookingConfirmedEvent(
                bookingId,
                eventId,
                List.copyOf(seatIds),
                confirmedAt
        ));
    }
}
