package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.SeatUpdateEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.List;

@Component
public class SeatUpdatePublisher {

    private final SeatStreamService seatStreamService;

    public SeatUpdatePublisher(SeatStreamService seatStreamService) {
        this.seatStreamService = seatStreamService;
    }

    public void publishAfterCommit(Long eventId, String action, List<Long> seatIds) {
        SeatUpdateEvent payload = new SeatUpdateEvent(
                eventId,
                action,
                seatIds == null ? List.of() : List.copyOf(seatIds),
                Instant.now()
        );

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    seatStreamService.broadcast(eventId, payload);
                }
            });
        } else {
            seatStreamService.broadcast(eventId, payload);
        }
    }
}
