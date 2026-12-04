package com.tripsaga.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;

/**
 * One payment attempt. The full card number is never stored: only the last four digits.
 *
 * charged_booking_id is set (to bookingId) only on a successful charge and is UNIQUE, so the
 * database itself refuses a second successful charge for the same booking, whatever the timing.
 * Declined attempts leave it null, so they never block a later attempt.
 */
@Entity
@Table(name = "payment")
public class Payment {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] REF_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Transaction reference shown to people, e.g. PAY-7KX2M9QD. Unique. */
    @Column(length = 24, unique = true)
    private String reference;

    /** Belongs to booking-service's database. Just a number here, never a foreign key. */
    @Column(name = "booking_id", nullable = false)
    private Long bookingId;

    /** = bookingId on a successful charge (kept after a refund), else null. UNIQUE. */
    @Column(name = "charged_booking_id", unique = true)
    private Long chargedBookingId;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    /** Last four digits of the card, or null (wallet, or not a valid card number). */
    @Column(name = "card_last4", length = 4)
    private String cardLast4;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private PaymentMethod method;

    /** booking-service's user id of the payer, from the verified login. Ownership is checked against it. */
    @Column(name = "user_id")
    private Long userId;

    /** For display in the admin view only; never used for access decisions. */
    @Column(length = 50)
    private String username;

    /** Shown when status is FAILED; null on success. */
    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** True when this object was returned for a repeated request instead of a new charge. Not stored. */
    @Transient
    private boolean replayed;

    protected Payment() {
        // required by JPA
    }

    private Payment(Long bookingId, BigDecimal amount, PaymentMethod method, String cardLast4, Long userId,
                    String username, PaymentStatus status, String failureReason) {
        this.reference = newReference();
        this.bookingId = bookingId;
        this.amount = amount;
        this.method = method;
        this.cardLast4 = cardLast4;
        this.userId = userId;
        this.username = username;
        this.status = status;
        this.failureReason = failureReason;
        this.chargedBookingId = status == PaymentStatus.SUCCESS ? bookingId : null;
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    static Payment card(PaymentRequest r, BigDecimal amount, String cardLast4, PaymentStatus status, String reason) {
        return new Payment(r.bookingId(), amount, PaymentMethod.CARD, cardLast4, r.userId(), r.username(), status, reason);
    }

    static Payment wallet(PaymentRequest r, BigDecimal amount, PaymentStatus status, String reason) {
        return new Payment(r.bookingId(), amount, PaymentMethod.WALLET, null, r.userId(), r.username(), status, reason);
    }

    static String newReference() {
        StringBuilder sb = new StringBuilder("PAY-");
        for (int i = 0; i < 8; i++) {
            sb.append(REF_CHARS[RANDOM.nextInt(REF_CHARS.length)]);
        }
        return sb.toString();
    }

    Payment asReplay() {
        this.replayed = true;
        return this;
    }

    public Long getId() { return id; }
    /** Rows from before references existed get PAY-L{id} at startup (PaymentBackfill). */
    public String getReference() { return reference; }
    public Long getBookingId() { return bookingId; }
    public BigDecimal getAmount() { return amount; }
    public String getCardLast4() { return cardLast4; }
    public PaymentStatus getStatus() { return status; }
    public PaymentMethod getMethod() { return method == null ? PaymentMethod.CARD : method; }
    public Long getUserId() { return userId; }
    public String getUsername() { return username; }
    public String getFailureReason() { return failureReason; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public boolean isReplayed() { return replayed; }
}
