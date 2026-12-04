package com.tripsaga.hotel;

/** The change clashes with the current state (a duplicate, or a stale room count). HTTP 409. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
