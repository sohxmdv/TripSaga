package com.tripsaga.booking;

import java.math.BigDecimal;

/** The fields of flight-service's GET /flights/{id} that booking-service uses. */
public record FlightDto(Long id, String flightNumber, String origin, String destination,
                        BigDecimal price, Integer availableSeats) {
}
