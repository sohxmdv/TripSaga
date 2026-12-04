package com.tripsaga.booking;

/** Error body, the same shape as the other services use. */
public record ErrorResponse(int status, String message) {
}
