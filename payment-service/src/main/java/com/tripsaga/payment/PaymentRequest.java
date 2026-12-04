package com.tripsaga.payment;

import java.math.BigDecimal;

/**
 * Body of POST /payments (internal: booking-service only).
 *
 * method defaults to CARD. userId and username are the logged-in user, as verified by
 * booking-service; userId is required for WALLET. The card number is only held in memory while
 * the request is processed; toString() masks it so it cannot leak into a log line.
 */
public record PaymentRequest(Long bookingId, BigDecimal amount, String cardNumber, PaymentMethod method, Long userId,
                             String username) {

    public PaymentRequest(Long bookingId, BigDecimal amount, String cardNumber) {
        this(bookingId, amount, cardNumber, null, null, null);
    }

    public PaymentRequest(Long bookingId, BigDecimal amount, String cardNumber, PaymentMethod method, Long userId) {
        this(bookingId, amount, cardNumber, method, userId, null);
    }

    public PaymentMethod methodOrDefault() {
        return method == null ? PaymentMethod.CARD : method;
    }

    @Override
    public String toString() {
        return "PaymentRequest[bookingId=" + bookingId + ", amount=" + amount + ", cardNumber=****, method="
                + methodOrDefault() + ", userId=" + userId + "]";
    }
}
