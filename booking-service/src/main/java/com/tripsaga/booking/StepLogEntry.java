package com.tripsaga.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.time.LocalDateTime;

/**
 * One line of a booking's step log. failureType is set only on a FAILED forward step:
 * SIMULATED for an admin failure rule, BUSINESS or TECHNICAL for a real failure.
 */
@Embeddable
public class StepLogEntry {

    @Enumerated(EnumType.STRING)
    @Column(name = "step", nullable = false, length = 20)
    private StepName step;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 20)
    private StepAction action;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 20)
    private StepOutcome outcome;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_type", length = 20)
    private FailureType failureType;

    @Column(name = "message", length = 500)
    private String message;

    @Column(name = "logged_at", nullable = false)
    private LocalDateTime timestamp;

    protected StepLogEntry() {
        // required by JPA
    }

    StepLogEntry(StepName step, StepAction action, StepOutcome outcome, FailureType failureType, String message) {
        this.step = step;
        this.action = action;
        this.outcome = outcome;
        this.failureType = failureType;
        this.message = message == null || message.length() <= 500 ? message : message.substring(0, 500);
        this.timestamp = LocalDateTime.now();
    }

    public StepName getStep() { return step; }
    public StepAction getAction() { return action; }
    public StepOutcome getOutcome() { return outcome; }
    public FailureType getFailureType() { return failureType; }
    public String getMessage() { return message; }
    public LocalDateTime getTimestamp() { return timestamp; }

    /** Compact form used in tests and logs, e.g. "HOTEL EXECUTE FAILED BUSINESS". */
    @Override
    public String toString() {
        return step + " " + action + " " + outcome + (failureType != null ? " " + failureType : "");
    }
}
