package com.tripsaga.hotel;

/** The hotel is sold out. A normal business refusal, mapped to HTTP 409. */
public class NoRoomsException extends RuntimeException {

    public NoRoomsException(String message) {
        super(message);
    }
}
