package com.tripsaga.payment;

/** The payment exists but cannot be refunded (it never succeeded). Mapped to HTTP 409. */
public class NotRefundableException extends RuntimeException {

    public NotRefundableException(String message) {
        super(message);
    }
}
