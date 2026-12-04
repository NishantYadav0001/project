package com.ticketbooking.booking;

import com.ticketbooking.common.IdempotencyResult;
import com.ticketbooking.common.IdempotencyService;
import com.ticketbooking.domain.exception.BookingNotFoundException;
import com.ticketbooking.domain.exception.InvalidLockTokenException;
import com.ticketbooking.domain.exception.PaymentFailedException;
import com.ticketbooking.payment.PaymentReceipt;
import com.ticketbooking.payment.PaymentService;
import org.springframework.stereotype.Service;

@Service
public class BookingLifecycleService {

    private static final String ENDPOINT_PREFIX = "POST:/api/bookings/";

    private final BookingRepository bookingRepository;
    private final IdempotencyService idempotencyService;
    private final PaymentService paymentService;
    private final BookingConfirmationTransaction confirmationTransaction;
    private final BookingReleaseTransaction releaseTransaction;

    public BookingLifecycleService(
            BookingRepository bookingRepository,
            IdempotencyService idempotencyService,
            PaymentService paymentService,
            BookingConfirmationTransaction confirmationTransaction,
            BookingReleaseTransaction releaseTransaction
    ) {
        this.bookingRepository = bookingRepository;
        this.idempotencyService = idempotencyService;
        this.paymentService = paymentService;
        this.confirmationTransaction = confirmationTransaction;
        this.releaseTransaction = releaseTransaction;
    }

    public IdempotencyResult<BookingOperationResponse> confirm(
            Long bookingId,
            BookingConfirmationRequest request,
            String idempotencyKey
    ) {
        String endpoint = confirmationEndpoint(bookingId);
        var existing = idempotencyService.find(
                idempotencyKey,
                endpoint,
                request,
                BookingOperationResponse.class
        );
        if (existing.isPresent()) {
            return existing.get();
        }

        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new BookingNotFoundException(
                        "Booking " + bookingId + " was not found."
                ));
        if (!booking.getUserId().equals(request.userId())) {
            throw new InvalidLockTokenException("Booking does not belong to this user.");
        }
        PaymentReceipt receipt;
        try {
            receipt = paymentService.charge(
                    bookingId,
                    request.userId(),
                    request.simulateDelayMs(),
                    request.simulateFailure()
            );
        } catch (PaymentFailedException exception) {
            return confirmationTransaction.recordPaymentFailure(
                    bookingId,
                    request,
                    idempotencyKey,
                    exception.getMessage()
            );
        }
        IdempotencyResult<BookingOperationResponse> result =
                confirmationTransaction.confirm(
                        bookingId, request, idempotencyKey, receipt.paymentReference()
                );
        if (result.responseBody().requiresRefund()) {
            paymentService.refund(bookingId, receipt.paymentReference());
        }
        return result;
    }

    public BookingOperationResponse release(Long bookingId, String userId) {
        return releaseTransaction.release(bookingId, userId);
    }

    private String confirmationEndpoint(Long bookingId) {
        return ENDPOINT_PREFIX + bookingId + "/confirm";
    }
}
