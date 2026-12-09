package com.tripsaga.booking;

import java.math.BigDecimal;

/**
 * User-safe event published after a booking reaches its final status (CONFIRMED or FAILED).
 */
public record BookingEvent(
        Long bookingId,
        String owner,
        String status,
        BigDecimal amount,
        Long flightId,
        Long hotelId,
        String message,
        String occurredAt) {
}
