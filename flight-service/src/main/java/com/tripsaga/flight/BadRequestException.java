package com.tripsaga.flight;

/** The request itself is invalid (for example a missing bookingId). Mapped to HTTP 400. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
