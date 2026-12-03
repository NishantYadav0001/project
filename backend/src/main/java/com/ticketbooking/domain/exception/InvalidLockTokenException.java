package com.ticketbooking.domain.exception;

public class InvalidLockTokenException extends RuntimeException {

    public InvalidLockTokenException(String message) {
        super(message);
    }
}
