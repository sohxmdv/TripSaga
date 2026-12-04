package com.tripsaga.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** One demo failure rule. At most one row per (type, targetId); targetId is null for the payment rules. */
@Entity
@Table(name = "failure_rule")
public class FailureRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FailureRuleType type;

    @Column(name = "target_id")
    private Long targetId;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "updated_by", length = 50)
    private String updatedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected FailureRule() {
        // required by JPA
    }

    FailureRule(FailureRuleType type, Long targetId) {
        this.type = type;
        this.targetId = targetId;
    }

    void set(boolean enabled, String by) {
        this.enabled = enabled;
        this.updatedBy = by;
        this.updatedAt = LocalDateTime.now();
    }

    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = LocalDateTime.now();
    }

    /** e.g. "fail flight 3", "decline payments". */
    String describe() {
        return switch (type) {
            case FLIGHT -> "fail flight " + targetId;
            case HOTEL -> "fail hotel " + targetId;
            case PAYMENT_DECLINE -> "decline payments";
            case AFTER_PAYMENT -> "fail after payment";
        };
    }

    public Long getId() { return id; }
    public FailureRuleType getType() { return type; }
    public Long getTargetId() { return targetId; }
    public boolean isEnabled() { return enabled; }
    public String getUpdatedBy() { return updatedBy; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
