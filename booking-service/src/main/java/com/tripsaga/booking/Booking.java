package com.tripsaga.booking;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One trip booking and the state of its saga. Every remote ID is stored as soon as it is known,
 * so compensation (and a human reading the table) knows exactly what has to be undone.
 * Only the last four card digits are stored.
 */
@Entity
@Table(name = "booking")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "flight_id", nullable = false)
    private Long flightId;

    @Column(name = "hotel_id", nullable = false)
    private Long hotelId;

    @Column(name = "total_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "card_last_four", length = 4)
    private String cardLastFour;

    /** Null on bookings from before wallets existed: those were paid by card. */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", length = 10)
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BookingStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "saga_step", nullable = false, length = 30)
    private SagaStep sagaStep;

    /** The user who made the booking. Null only for bookings made before logins existed. */
    @Column(name = "owner_id")
    private Long ownerId;

    @Column(name = "owner_username", length = 50)
    private String ownerUsername;

    @Column(name = "flight_reservation_id")
    private Long flightReservationId;

    @Column(name = "hotel_reservation_id")
    private Long hotelReservationId;

    @Column(name = "payment_id")
    private Long paymentId;

    /** payment-service's transaction reference (PAY-...), shown to people instead of the id. */
    @Column(name = "payment_reference", length = 24)
    private String paymentReference;

    /** SUCCESS or FAILED as payment-service reported it; only a SUCCESS payment is refunded. */
    @Column(name = "payment_status", length = 20)
    private String paymentStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_type", length = 20)
    private FailureType failureType;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    /** null while no compensation was needed; true/false once it ran. */
    @Column(name = "compensation_complete")
    private Boolean compensationComplete;

    /** Human-readable record of each compensation action and its result. */
    @Column(name = "compensation_log", length = 1000)
    private String compensationLog;

    /** Ordered step log: every forward step and every compensation, with its outcome. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "booking_step", joinColumns = @JoinColumn(name = "booking_id"))
    @OrderColumn(name = "seq")
    private List<StepLogEntry> steps = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Booking() {
        // required by JPA
    }

    public Booking(Long flightId, Long hotelId, BigDecimal totalAmount, String cardLastFour, PaymentMethod paymentMethod,
                   CurrentUser owner) {
        this.paymentMethod = paymentMethod;
        this.ownerId = owner.id();
        this.ownerUsername = owner.username();
        this.flightId = flightId;
        this.hotelId = hotelId;
        this.totalAmount = totalAmount;
        this.cardLastFour = cardLastFour;
        this.status = BookingStatus.PENDING;
        this.sagaStep = SagaStep.STARTED;
    }

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    // ---------- saga transitions ----------

    void flightReserved(Long reservationId) {
        this.flightReservationId = reservationId;
        this.sagaStep = SagaStep.FLIGHT_RESERVED;
    }

    void hotelReserved(Long reservationId) {
        this.hotelReservationId = reservationId;
        this.sagaStep = SagaStep.HOTEL_RESERVED;
    }

    /** Records the payment whatever its outcome; only a successful one advances the step. */
    void paymentRecorded(Long paymentId, String paymentReference, String paymentStatus) {
        this.paymentId = paymentId;
        this.paymentReference = paymentReference;
        this.paymentStatus = paymentStatus;
        if ("SUCCESS".equals(paymentStatus)) {
            this.sagaStep = SagaStep.PAYMENT_COMPLETED;
        }
    }

    void confirm() {
        this.status = BookingStatus.CONFIRMED;
        this.sagaStep = SagaStep.COMPLETED;
    }

    void startCompensation(FailureType type, String reason) {
        this.failureType = type;
        this.failureReason = truncate(reason, 500);
        this.sagaStep = SagaStep.COMPENSATING;
    }

    void appendCompensationLog(String entry) {
        String next = compensationLog == null ? entry : compensationLog + "; " + entry;
        this.compensationLog = truncate(next, 1000);
    }

    void fail(boolean compensationComplete) {
        this.status = BookingStatus.FAILED;
        this.compensationComplete = compensationComplete;
        this.sagaStep = compensationComplete ? SagaStep.COMPENSATED : SagaStep.COMPENSATION_FAILED;
    }

    void addStep(StepName step, StepAction action, StepOutcome outcome, FailureType failureType, String message) {
        steps.add(new StepLogEntry(step, action, outcome, failureType, message));
    }

    boolean isPaid() {
        return paymentId != null && "SUCCESS".equals(paymentStatus);
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    // ---------- getters ----------

    public Long getId() { return id; }
    public Long getFlightId() { return flightId; }
    public Long getHotelId() { return hotelId; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public String getCardLastFour() { return cardLastFour; }
    public PaymentMethod getPaymentMethod() { return paymentMethod == null ? PaymentMethod.CARD : paymentMethod; }
    public BookingStatus getStatus() { return status; }
    public SagaStep getSagaStep() { return sagaStep; }
    public Long getOwnerId() { return ownerId; }
    public String getOwnerUsername() { return ownerUsername; }
    public List<StepLogEntry> getSteps() { return Collections.unmodifiableList(steps); }
    public Long getFlightReservationId() { return flightReservationId; }
    public Long getHotelReservationId() { return hotelReservationId; }
    public Long getPaymentId() { return paymentId; }
    public String getPaymentReference() { return paymentReference; }
    public String getPaymentStatus() { return paymentStatus; }
    public FailureType getFailureType() { return failureType; }
    public String getFailureReason() { return failureReason; }
    public Boolean getCompensationComplete() { return compensationComplete; }
    public String getCompensationLog() { return compensationLog; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
