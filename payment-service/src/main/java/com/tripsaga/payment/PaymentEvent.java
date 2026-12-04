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
 * Status history of a payment: CHARGED or DECLINED when it is created, REFUNDED when the money
 * goes back. Written in the same transaction as the change it records. (payment_id, type) is
 * unique, so each step appears at most once.
 */
@Entity
@Table(name = "payment_event",
        uniqueConstraints = @UniqueConstraint(name = "uk_payment_event_type", columnNames = {"payment_id", "type"}))
public class PaymentEvent {

    public enum Type { CHARGED, DECLINED, REFUNDED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_id", nullable = false)
    private Long paymentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Type type;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(length = 200)
    private String detail;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected PaymentEvent() {
        // required by JPA
    }

    PaymentEvent(Long paymentId, Type type, BigDecimal amount, String detail) {
        this.paymentId = paymentId;
        this.type = type;
        this.amount = amount;
        this.detail = detail;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Long getPaymentId() { return paymentId; }
    public Type getType() { return type; }
    public BigDecimal getAmount() { return amount; }
    public String getDetail() { return detail; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
