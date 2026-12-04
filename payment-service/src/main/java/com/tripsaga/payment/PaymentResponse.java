package com.tripsaga.payment;

/** Returned by POST /payments. failureReason is null when status is SUCCESS. */
public record PaymentResponse(Long paymentId, PaymentStatus status, String failureReason) {
}
