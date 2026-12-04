package com.tripsaga.payment;

/**
 * Result of a refund request. created is true for the request that actually performed the refund,
 * and false when the payment had already been refunded and the existing refund is returned.
 */
public record RefundOutcome(Refund refund, boolean created) {
}
