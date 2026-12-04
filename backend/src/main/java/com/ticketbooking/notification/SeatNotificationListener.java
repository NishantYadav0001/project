package com.ticketbooking.notification;

import com.ticketbooking.api.dto.SeatUpdateEvent;
import com.ticketbooking.application.service.SeatStreamService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class SeatNotificationListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(SeatNotificationListener.class);

    private final SeatStreamService seatStreamService;

    public SeatNotificationListener(SeatStreamService seatStreamService) {
        this.seatStreamService = seatStreamService;
    }

    @Async("notificationExecutor")
    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT,
            fallbackExecution = true
    )
    public void onSeatStateChanged(SeatStateChangedEvent event) {
        seatStreamService.broadcast(event.eventId(), new SeatUpdateEvent(
                event.eventId(),
                event.action(),
                event.seatIds(),
                event.occurredAt()
        ));
    }

    @Async("notificationExecutor")
    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT,
            fallbackExecution = true
    )
    public void onBookingConfirmed(BookingConfirmedEvent event) {
        LOGGER.info(
                "Mock e-ticket and QR confirmation generated for booking {} with seats {}",
                event.bookingId(),
                event.seatIds()
        );
    }
}
