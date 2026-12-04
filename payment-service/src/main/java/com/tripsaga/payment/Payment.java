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

/**
 * One payment attempt. Note what is NOT here: the full card number. Only the last four digits
 * are ever stored.
 */
@Entity
@Table(name = "payment")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Belongs to booking-service's database. Just a number here, never a foreign key. */
    @Column(name = "booking_id", nullable = false)
    private Long bookingId;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    /** Last four digits of the card, or null when the card number was not a valid number. */
    @Column(name = "card_last4", length = 4)
    private String cardLast4;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    /** Shown to the user on the result screen when status is FAILED; null on success. */
    @Column(name = "failure_reason")
    private String failureReason;

    protected Payment() {
        // required by JPA
    }

    public Payment(Long bookingId, BigDecimal amount, String cardLast4,
                   PaymentStatus status, String failureReason) {
        this.bookingId = bookingId;
        this.amount = amount;
        this.cardLast4 = cardLast4;
        this.status = status;
        this.failureReason = failureReason;
    }

    public Long getId() {
        return id;
    }

    public Long getBookingId() {
        return bookingId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCardLast4() {
        return cardLast4;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getFailureReason() {
        return failureReason;
    }
}
