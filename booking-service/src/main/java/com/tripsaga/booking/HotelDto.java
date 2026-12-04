package com.tripsaga.booking;

import java.math.BigDecimal;

/** The fields of hotel-service's GET /hotels/{id} that booking-service uses. */
public record HotelDto(Long id, String name, String city, BigDecimal pricePerNight, Integer availableRooms) {
}
