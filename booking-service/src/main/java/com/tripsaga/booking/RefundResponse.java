package com.tripsaga.booking;

import java.math.BigDecimal;

/** Returned by POST /payments/{paymentId}/refunds. */
public record RefundResponse(Long refundId, Long paymentId, String status, BigDecimal amount) {
}
