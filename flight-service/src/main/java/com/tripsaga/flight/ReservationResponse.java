package com.tripsaga.flight;

/** Returned by the reserve and release endpoints. */
public record ReservationResponse(Long reservationId, ReservationStatus status) {
}
