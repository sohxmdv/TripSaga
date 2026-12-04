package com.tripsaga.booking;

/**
 * The last step the saga reached, saved after every step. Together with the stored reservation
 * and payment IDs it shows exactly how far a booking got and what was undone.
 */
public enum SagaStep {
    STARTED,
    FLIGHT_RESERVED,
    HOTEL_RESERVED,
    PAYMENT_COMPLETED,
    COMPLETED,
    COMPENSATING,
    COMPENSATED,
    COMPENSATION_FAILED
}
