package com.tripsaga.booking;

/** Body of POST /flights/{id}/reservations and POST /hotels/{id}/reservations. */
public record ReserveRequest(Long bookingId) {
}
