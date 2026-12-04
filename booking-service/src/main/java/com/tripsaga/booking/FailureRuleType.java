package com.tripsaga.booking;

/**
 * Admin-managed failure rules, checked in saga order.
 * FLIGHT and HOTEL target one flight or hotel id; the other two apply to every booking.
 */
public enum FailureRuleType {
    /** Fail the flight step for this flight id; flight-service is not called. */
    FLIGHT,
    /** Fail the hotel step for this hotel id; hotel-service is not called. */
    HOTEL,
    /** Decline every payment; payment-service is not called. */
    PAYMENT_DECLINE,
    /** Let all three steps succeed, then fail before confirming (forces a refund). */
    AFTER_PAYMENT;

    boolean needsTarget() {
        return this == FLIGHT || this == HOTEL;
    }
}
