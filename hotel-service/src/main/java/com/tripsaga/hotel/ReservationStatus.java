package com.tripsaga.hotel;

/**
 * RESERVED: the room is taken for a booking (during the saga and after success).
 * RELEASED: the compensation ran and the room went back to inventory.
 */
public enum ReservationStatus {
    RESERVED,
    RELEASED
}
