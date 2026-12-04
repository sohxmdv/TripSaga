package com.tripsaga.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * The record of one refund. There is at most one refund per payment: payment_id is unique, so even
 * if the application logic were ever wrong, the database would refuse a second refund.
 */
@Entity
@Table(name = "refund")
public class Refund {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Plain column, deliberately not a @ManyToOne: keeps the entity simple. */
    @Column(name = "payment_id", nullable = false, unique = true)
    private Long paymentId;

    /** The amount refunded: always the full amount of the payment. */
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RefundStatus status;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected Refund() {
        // required by JPA
    }

    public Refund(Long paymentId, BigDecimal amount, RefundStatus status) {
        this.paymentId = paymentId;
        this.amount = amount;
        this.status = status;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public Long getPaymentId() {
        return paymentId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public RefundStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
