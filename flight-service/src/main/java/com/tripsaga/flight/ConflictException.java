package com.tripsaga.flight;

/** The change clashes with the current state (a duplicate, or a stale seat count). HTTP 409. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
