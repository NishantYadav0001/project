package com.ticketbooking.domain.exception;

public class SeatAlreadyLockedException extends RuntimeException {

    public SeatAlreadyLockedException(String message) {
        super(message);
    }

    public SeatAlreadyLockedException(String message, Throwable cause) {
        super(message, cause);
    }
}
