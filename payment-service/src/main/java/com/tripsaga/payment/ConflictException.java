package com.tripsaga.payment;

/** The request clashes with what already happened (e.g. a booking already charged differently). HTTP 409. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
