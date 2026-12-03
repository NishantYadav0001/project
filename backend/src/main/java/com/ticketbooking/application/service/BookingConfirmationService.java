package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.BookingConfirmationResponse;
import com.ticketbooking.api.dto.ConfirmBookingRequest;

public interface BookingConfirmationService {

    BookingConfirmationResponse confirmBooking(
            ConfirmBookingRequest request,
            String idempotencyKey
    );
}
