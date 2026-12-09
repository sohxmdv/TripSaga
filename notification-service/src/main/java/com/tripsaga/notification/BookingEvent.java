package com.tripsaga.notification;

import java.math.BigDecimal;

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
