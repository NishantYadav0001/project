package com.ticketbooking.api;

import com.ticketbooking.api.controller.BookingController;
import com.ticketbooking.application.service.BookingConfirmationService;
import com.ticketbooking.application.strategy.BookingStrategyFactory;
import com.ticketbooking.booking.BookingLifecycleService;
import com.ticketbooking.booking.BookingReservationResponse;
import com.ticketbooking.booking.BookingReservationService;
import com.ticketbooking.booking.ReserveBookingRequest;
import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.LockStrategyType;
import com.ticketbooking.domain.exception.InvalidBookingRequestException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BookingControllerExperimentGateTest {

    @Test
    void unsafeStrategiesAreRejectedOutsideExperimentMode() {
        BookingController controller = controller(false);
        ReserveBookingRequest request =
                new ReserveBookingRequest(1L, List.of(1L), "buyer");

        for (String strategy : List.of("NAIVE", "JVM_LOCAL", "REDIS_NO_BACKSTOP")) {
            assertThrows(
                    InvalidBookingRequestException.class,
                    () -> controller.reserveSeats(
                            request,
                            "gate-" + strategy,
                            strategy
                    ),
                    strategy
            );
        }
    }

    @Test
    void unsafeStrategiesAreAcceptedInsideExperimentMode() {
        BookingReservationService reservationService =
                mock(BookingReservationService.class);
        BookingController controller = controller(true, reservationService);
        ReserveBookingRequest request =
                new ReserveBookingRequest(1L, List.of(1L), "buyer");

        BookingReservationResponse response = mock(BookingReservationResponse.class);
        when(reservationService.reserve(
                any(ReserveBookingRequest.class),
                anyString(),
                eq(LockStrategyType.NAIVE)
        )).thenReturn(new IdempotencyResult<>(201, response));

        assertDoesNotThrow(() -> controller.reserveSeats(
                request,
                "gate-naive",
                "NAIVE"
        ));
    }

    private BookingController controller(boolean experimentMode) {
        return controller(experimentMode, mock(BookingReservationService.class));
    }

    private BookingController controller(
            boolean experimentMode,
            BookingReservationService reservationService
    ) {
        return new BookingController(
                mock(BookingStrategyFactory.class),
                mock(BookingConfirmationService.class),
                reservationService,
                mock(BookingLifecycleService.class),
                LockStrategyType.REDIS,
                experimentMode
        );
    }
}
