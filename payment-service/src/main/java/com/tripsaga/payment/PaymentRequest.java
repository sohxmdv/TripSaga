package com.tripsaga.payment;

import java.math.BigDecimal;

/**
 * Body of POST /payments.
 *
 * The card number is only held in memory while the request is processed. toString() masks it so
 * the number cannot leak into a log line or an error message by accident.
 */
public record PaymentRequest(Long bookingId, BigDecimal amount, String cardNumber) {

    @Override
    public String toString() {
        return "PaymentRequest[bookingId=" + bookingId + ", amount=" + amount + ", cardNumber=****]";
    }
}
