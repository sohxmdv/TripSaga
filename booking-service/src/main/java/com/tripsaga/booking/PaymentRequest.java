package com.tripsaga.booking;

import java.math.BigDecimal;

/**
 * Body of payment-service's POST /payments. userId and username are the booking's owner (from the
 * verified login); payment-service files the payment under them. For WALLET, cardNumber is null. toString() masks the card so it cannot leak into a log line.
 */
public record PaymentRequest(Long bookingId, BigDecimal amount, String cardNumber, PaymentMethod method, Long userId,
                             String username) {

    @Override
    public String toString() {
        return "PaymentRequest[bookingId=" + bookingId + ", amount=" + amount + ", cardNumber=****, method="
                + method + ", userId=" + userId + "]";
    }
}
