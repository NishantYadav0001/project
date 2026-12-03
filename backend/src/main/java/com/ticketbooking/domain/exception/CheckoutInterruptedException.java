package com.ticketbooking.domain.exception;

public class CheckoutInterruptedException extends RuntimeException {

    public CheckoutInterruptedException(String message, Throwable cause) {
        super(message, cause);
    }
}
