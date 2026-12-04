package com.ticketbooking.payment;

import com.ticketbooking.domain.exception.PaymentFailedException;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MockPaymentServiceTest {

    @Test
    void successfulPaymentIsReusedForTheSameBooking() {
        MockPaymentService service = new MockPaymentService(Duration.ZERO, 30_000);

        PaymentReceipt first = service.charge(42L, "buyer", 0L, false);
        PaymentReceipt replay = service.charge(42L, "buyer", 500L, false);

        assertEquals(first, replay);
    }

    @Test
    void failedPaymentDoesNotCreateASuccessfulReceipt() {
        MockPaymentService service = new MockPaymentService(Duration.ZERO, 30_000);

        assertThrows(
                PaymentFailedException.class,
                () -> service.charge(43L, "buyer", 0L, true)
        );
        PaymentReceipt retry = service.charge(43L, "buyer", 0L, false);

        assertTrue(retry.paymentReference().startsWith("mock-"));
    }
}
