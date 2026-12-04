package com.tripsaga.booking;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * What the API returns for a booking. The card appears only as its last four digits.
 * The user view (adminView = false) never reveals that a failure was simulated: failureType is
 * left out everywhere, and a simulated failure carries an ordinary failure message instead.
 */
public record BookingResponse(
        Long id,
        String ownerUsername,
        Long flightId,
        Long hotelId,
        BigDecimal totalAmount,
        String cardLastFour,
        PaymentMethod paymentMethod,
        BookingStatus status,
        SagaStep sagaStep,
        Long flightReservationId,
        Long hotelReservationId,
        Long paymentId,
        String paymentReference,
        FailureType failureType,
        String failureReason,
        Boolean compensationComplete,
        String compensationLog,
        List<Step> steps,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    /** One step log entry, in the order it happened. */
    public record Step(StepName step, StepAction action, StepOutcome outcome, FailureType failureType,
                       String message, LocalDateTime timestamp) {
    }

    static BookingResponse from(Booking b, boolean adminView) {
        List<Step> steps = b.getSteps().stream()
                .map(s -> new Step(s.getStep(), s.getAction(), s.getOutcome(),
                        adminView ? s.getFailureType() : null,
                        !adminView && s.getFailureType() == FailureType.SIMULATED ? neutral(s.getStep()) : s.getMessage(),
                        s.getTimestamp()))
                .toList();
        String reason = b.getFailureReason();
        if (!adminView && b.getFailureType() == FailureType.SIMULATED) {
            reason = b.getSteps().stream()
                    .filter(s -> s.getAction() == StepAction.EXECUTE && s.getOutcome() == StepOutcome.FAILED)
                    .map(s -> neutral(s.getStep())).findFirst().orElse(neutral(StepName.CONFIRM));
        }
        return new BookingResponse(b.getId(), b.getOwnerUsername(), b.getFlightId(), b.getHotelId(),
                b.getTotalAmount(), b.getCardLastFour(), b.getPaymentMethod(), b.getStatus(), b.getSagaStep(),
                b.getFlightReservationId(), b.getHotelReservationId(), b.getPaymentId(), b.getPaymentReference(),
                adminView ? b.getFailureType() : null, reason, b.getCompensationComplete(),
                b.getCompensationLog(), steps, b.getCreatedAt(), b.getUpdatedAt());
    }

    /** What a user is told when an admin rule made a step fail: an ordinary failure, nothing about simulation. */
    static String neutral(StepName step) {
        return switch (step) {
            case FLIGHT -> "Flight reservation failed: the seat could not be reserved";
            case HOTEL -> "Hotel reservation failed: the room could not be reserved";
            case PAYMENT -> "Payment declined: the payment could not be completed";
            case CONFIRM -> "Confirmation failed: the booking could not be confirmed";
        };
    }
}
