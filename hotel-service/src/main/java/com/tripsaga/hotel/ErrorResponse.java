package com.tripsaga.hotel;

/** Error body, so booking-service can show a readable reason on the result screen. */
public record ErrorResponse(int status, String message) {
}
