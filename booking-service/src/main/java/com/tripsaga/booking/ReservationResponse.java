package com.tripsaga.booking;

/** Returned by the flight/hotel reserve and release endpoints. status is RESERVED or RELEASED. */
public record ReservationResponse(Long reservationId, String status) {
}
