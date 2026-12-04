package com.tripsaga.booking;

/**
 * Returned by payment-service's POST /payments. status is SUCCESS or FAILED (REFUNDED only when a
 * booking that was already charged and refunded is paid again). reference is the transaction
 * reference people see (PAY-...). replayed = this is an earlier charge returned again, not a new one.
 */
public record PaymentResponse(Long paymentId, String reference, String status, String failureReason, boolean replayed) {

    public PaymentResponse(Long paymentId, String status, String failureReason) {
        this(paymentId, null, status, failureReason, false);
    }

    public boolean isSuccess() {
        return "SUCCESS".equals(status);
    }
}
