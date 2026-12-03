package com.tripsaga.hotel;

/** Body of POST /hotels/{id}/reservations. */
public record ReserveRequest(Long bookingId) {
}
