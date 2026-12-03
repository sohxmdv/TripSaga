package com.tripsaga.flight;

/** Body of POST /flights/{id}/reservations. */
public record ReserveRequest(Long bookingId) {
}
