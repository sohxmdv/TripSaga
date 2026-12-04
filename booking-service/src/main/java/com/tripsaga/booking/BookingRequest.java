package com.tripsaga.booking;

/**
 * Body of POST /bookings. There is no amount: the price is always looked up server-side.
 * simulateFailureAt is no longer accepted (failures are admin rules now); it is declared only so a
 * client still sending it gets a clear 400 instead of having it silently ignored.
 * toString() masks the card so it cannot leak into a log line.
 */
public record BookingRequest(Long flightId, Long hotelId, String cardNumber, PaymentMethod paymentMethod,
                             Object simulateFailureAt) {

    public BookingRequest(Long flightId, Long hotelId, String cardNumber) {
        this(flightId, hotelId, cardNumber, null, null);
    }

    /** CARD when left out, so existing clients are unchanged. */
    public PaymentMethod method() {
        return paymentMethod == null ? PaymentMethod.CARD : paymentMethod;
    }

    @Override
    public String toString() {
        return "BookingRequest[flightId=" + flightId + ", hotelId=" + hotelId + ", cardNumber=****, paymentMethod=" + method() + "]";
    }
}
