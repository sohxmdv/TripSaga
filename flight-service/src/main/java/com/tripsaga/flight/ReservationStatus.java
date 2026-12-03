package com.tripsaga.flight;

/**
 * RESERVED: the seat is taken for a booking (during the saga and after success).
 * RELEASED: the compensation ran and the seat went back to inventory.
 */
public enum ReservationStatus {
    RESERVED,
    RELEASED
}
