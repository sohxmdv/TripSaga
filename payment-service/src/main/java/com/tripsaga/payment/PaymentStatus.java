package com.tripsaga.payment;

/**
 * SUCCESS: the (mock) charge went through.
 * FAILED: the charge was refused. This is a normal business outcome, not a technical error.
 * REFUNDED: a SUCCESS payment that was later refunded. POST /payments only ever answers SUCCESS or
 * FAILED; REFUNDED appears on the stored row once POST /payments/{id}/refunds has run.
 */
public enum PaymentStatus {
    SUCCESS,
    FAILED,
    REFUNDED
}
