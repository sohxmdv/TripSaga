package com.tripsaga.flight;

/** The flight is sold out. A normal business refusal, mapped to HTTP 409. */
public class NoSeatsException extends RuntimeException {

    public NoSeatsException(String message) {
        super(message);
    }
}
