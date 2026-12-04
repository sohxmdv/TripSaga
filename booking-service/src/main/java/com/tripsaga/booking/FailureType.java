package com.tripsaga.booking;

/**
 * BUSINESS: the other service answered and said no (sold out = 409, payment status FAILED).
 * TECHNICAL: no usable answer (timeout, connection refused, HTTP 5xx, unexpected error).
 * SIMULATED: an admin failure rule made the step fail on purpose.
 * Only the admin view of a booking shows it; users see an ordinary failure.
 */
public enum FailureType {
    BUSINESS,
    TECHNICAL,
    SIMULATED
}
