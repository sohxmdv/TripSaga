package com.tripsaga.payment;

/**
 * Returned by POST /payments. failureReason is null on success. replayed = true when the booking
 * had already been charged and this is that same charge, not a new one.
 */
public record PaymentResponse(Long paymentId, String reference, PaymentStatus status, String failureReason,
                              boolean replayed) {

    static PaymentResponse from(Payment p) {
        return new PaymentResponse(p.getId(), p.getReference(), p.getStatus(), p.getFailureReason(), p.isReplayed());
    }
}
