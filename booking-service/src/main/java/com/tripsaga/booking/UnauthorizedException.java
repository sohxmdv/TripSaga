package com.tripsaga.booking;

/** 401: no valid token, or a wrong username/password. */
public class UnauthorizedException extends RuntimeException {
    public UnauthorizedException(String message) {
        super(message);
    }
}
