package com.tripsaga.payment;

/** Error body, so booking-service can show a readable reason. */
public record ErrorResponse(int status, String message) {
}
