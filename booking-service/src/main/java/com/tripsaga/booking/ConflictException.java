package com.tripsaga.booking;

/** 409: the request clashes with existing data, e.g. a username that is already taken. */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
