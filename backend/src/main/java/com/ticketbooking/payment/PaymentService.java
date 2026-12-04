package com.ticketbooking.payment;

public interface PaymentService {

    PaymentReceipt charge(
            Long bookingId,
            String userId,
            Long simulateDelayMs,
            boolean simulateFailure
    );

    void refund(Long bookingId, String paymentReference);
}
