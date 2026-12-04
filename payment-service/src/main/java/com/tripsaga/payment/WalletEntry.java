package com.tripsaga.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One movement of a wallet balance. (payment_id, type) is unique: a payment can be debited at most
 * once and credited back at most once, even if a request is repeated.
 */
@Entity
@Table(name = "wallet_entry",
        uniqueConstraints = @UniqueConstraint(name = "uk_wallet_entry_payment_type", columnNames = {"payment_id", "type"}))
public class WalletEntry {

    public enum Type { DEBIT, REFUND_CREDIT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(name = "payment_id", nullable = false)
    private Long paymentId;

    /** Balance right after this movement (null on rows from before this column existed). */
    @Column(name = "balance_after", precision = 10, scale = 2)
    private BigDecimal balanceAfter;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected WalletEntry() {
        // required by JPA
    }

    WalletEntry(Long userId, Type type, BigDecimal amount, Long paymentId, BigDecimal balanceAfter) {
        this.balanceAfter = balanceAfter;
        this.userId = userId;
        this.type = type;
        this.amount = amount;
        this.paymentId = paymentId;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public Type getType() { return type; }
    public BigDecimal getAmount() { return amount; }
    public Long getPaymentId() { return paymentId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public BigDecimal getBalanceAfter() { return balanceAfter; }
}
