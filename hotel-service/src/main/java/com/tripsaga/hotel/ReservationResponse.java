package com.tripsaga.hotel;

/** Returned by the reserve and release endpoints. */
public record ReservationResponse(Long reservationId, ReservationStatus status) {
}
