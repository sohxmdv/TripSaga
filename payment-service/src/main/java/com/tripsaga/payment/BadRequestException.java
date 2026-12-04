package com.tripsaga.payment;

/** The request itself is invalid (a missing or impossible field). Mapped to HTTP 400. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
