package com.tripsaga.payment;

import java.math.BigDecimal;

/** Returned by POST /payments/{paymentId}/refunds. */
public record RefundResponse(Long refundId, Long paymentId, RefundStatus status, BigDecimal amount) {
}
