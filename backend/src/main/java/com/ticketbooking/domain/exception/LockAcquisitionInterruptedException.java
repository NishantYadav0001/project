package com.ticketbooking.domain.exception;

public class LockAcquisitionInterruptedException extends RuntimeException {

    public LockAcquisitionInterruptedException(String message, Throwable cause) {
        super(message, cause);
    }
}
