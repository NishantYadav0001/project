package com.ticketbooking.payment;

import com.ticketbooking.domain.exception.CheckoutInterruptedException;
import com.ticketbooking.domain.exception.InvalidBookingRequestException;
import com.ticketbooking.domain.exception.PaymentFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class MockPaymentService implements PaymentService {

    private static final Logger LOGGER = LoggerFactory.getLogger(MockPaymentService.class);

    private final Duration defaultDelay;
    private final long maximumDelayMs;
    private final ConcurrentMap<Long, PaymentReceipt> successfulPayments = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, Object> paymentMonitors = new ConcurrentHashMap<>();
    private final Set<String> refundedReferences = ConcurrentHashMap.newKeySet();

    public MockPaymentService(
            @Value("${app.payment.delay:200ms}") Duration defaultDelay,
            @Value("${app.payment.max-delay-ms:30000}") long maximumDelayMs
    ) {
        this.defaultDelay = defaultDelay;
        this.maximumDelayMs = maximumDelayMs;
    }

    @Override
    public PaymentReceipt charge(
            Long bookingId,
            String userId,
            Long simulateDelayMs,
            boolean simulateFailure
    ) {
        Object monitor = paymentMonitors.computeIfAbsent(bookingId, ignored -> new Object());
        synchronized (monitor) {
            PaymentReceipt existing = successfulPayments.get(bookingId);
            if (existing != null) {
                return existing;
            }
            if (simulateFailure) {
                throw new PaymentFailedException("Mock payment was declined.");
            }
            long delayMs = simulateDelayMs == null ? defaultDelay.toMillis() : simulateDelayMs;
            if (delayMs < 0 || delayMs > maximumDelayMs) {
                throw new InvalidBookingRequestException(
                        "simulateDelayMs must be between 0 and " + maximumDelayMs + "."
                );
            }
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new CheckoutInterruptedException(
                            "Payment processing was interrupted.", exception
                    );
                }
            }
            PaymentReceipt receipt = new PaymentReceipt("mock-" + UUID.randomUUID());
            successfulPayments.put(bookingId, receipt);
            LOGGER.info("Mock payment approved for booking {}", bookingId);
            return receipt;
        }
    }

    @Override
    public void refund(Long bookingId, String paymentReference) {
        if (refundedReferences.add(paymentReference)) {
            LOGGER.warn(
                    "Mock refund triggered for booking {} with payment reference {}",
                    bookingId,
                    paymentReference
            );
        }
    }
}
