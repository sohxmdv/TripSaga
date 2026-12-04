package com.tripsaga.booking;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** payment-service's view of one wallet: balance and the latest movements. */
public record WalletDto(Long userId, BigDecimal balance, List<Entry> entries) {

    public record Entry(String type, BigDecimal amount, Long paymentId, LocalDateTime createdAt) {
    }
}
