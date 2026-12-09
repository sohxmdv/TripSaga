package com.tripsaga.booking;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Orchestration-based Saga: this class alone decides the order of steps and the compensations.
 *
 * Forward:      save PENDING -> reserve flight -> reserve hotel -> pay -> CONFIRMED
 * Compensation: refund payment (if paid) -> release hotel -> release flight -> FAILED
 * Every step and every compensation is also appended to the booking's step log.
 * Admin failure rules (FailureRuleService) are read once per booking; the first step whose rule
 * matches fails as SIMULATED, without calling that service.
 *
 * There is deliberately no @Transactional here: a database transaction must not stay open while
 * waiting on remote services. Each repository.save() commits on its own, so every step and every
 * remote ID is stored the moment it is known.
 */
@Service
public class BookingSagaOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(BookingSagaOrchestrator.class);
    private static final Pattern CARD_DIGITS = Pattern.compile("\\d{12,19}");

    private final BookingRepository bookingRepository;
    private final FlightClient flightClient;
    private final HotelClient hotelClient;
    private final PaymentClient paymentClient;
    private final CompensationRunner compensationRunner;
    private final FailureRuleService failureRules;
    private final BookingEventPublisher eventPublisher;

    public BookingSagaOrchestrator(BookingRepository bookingRepository, FlightClient flightClient,
                                   HotelClient hotelClient, PaymentClient paymentClient,
                                   CompensationRunner compensationRunner, FailureRuleService failureRules,
                                   BookingEventPublisher eventPublisher) {
        this.failureRules = failureRules;
        this.bookingRepository = bookingRepository;
        this.flightClient = flightClient;
        this.hotelClient = hotelClient;
        this.paymentClient = paymentClient;
        this.compensationRunner = compensationRunner;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Validates and prices the request (400/404/503 without creating anything), then runs the saga.
     * Once the booking row exists, this always returns it, CONFIRMED or FAILED.
     */
    public Booking book(BookingRequest request, CurrentUser owner) {
        String card = validate(request);
        FlightDto flight = lookup("flight-service", "Flight " + request.flightId(),
                () -> flightClient.getFlight(request.flightId()));
        HotelDto hotel = lookup("hotel-service", "Hotel " + request.hotelId(),
                () -> hotelClient.getHotel(request.hotelId()));
        if (flight.price() == null || hotel.pricePerNight() == null) {
            throw new ServiceUnavailableException("Price information is unavailable");
        }
        BigDecimal total = flight.price().add(hotel.pricePerNight());

        FailureRuleService.ActiveRules rules = failureRules.snapshot();
        String lastFour = card == null ? null : card.substring(card.length() - 4);
        Booking booking = bookingRepository.save(new Booking(
                request.flightId(), request.hotelId(), total, lastFour, request.method(), owner));
        log.info("Booking {}: created PENDING for {}, total {}, active failure rules {}", booking.getId(),
                owner.username(), total, rules.rules().size());

        StepName current = StepName.FLIGHT;
        try {
            booking = reserveFlight(booking, rules);
            current = StepName.HOTEL;
            booking = reserveHotel(booking, rules);
            current = StepName.PAYMENT;
            booking = pay(booking, card, rules);
            current = StepName.CONFIRM;
            failIfRule(rules.match(FailureRuleType.AFTER_PAYMENT, null), "Simulated failure after payment");
            booking.confirm();
            booking.addStep(StepName.CONFIRM, StepAction.EXECUTE, StepOutcome.SUCCESS, null, "Booking confirmed");
            booking = bookingRepository.save(booking);
            log.info("Booking {}: CONFIRMED", booking.getId());
            eventPublisher.publish(booking);
            return booking;
        } catch (SagaStepFailedException e) {
            return compensate(booking, current, e.getType(), e.getMessage());
        } catch (RuntimeException e) {
            // e.g. a database error while saving a step: still undo what was done.
            log.error("Booking {}: unexpected error during saga", booking.getId(), e);
            return compensate(booking, current, FailureType.TECHNICAL, "Unexpected error: " + e.getClass().getSimpleName());
        }
    }

    // ---------- forward steps ----------

    /** Admin rule: fail this step on purpose, before (and instead of) calling the remote service. */
    private static void failIfRule(java.util.Optional<FailureRule> rule, String what) {
        rule.ifPresent(r -> {
            throw new SagaStepFailedException(FailureType.SIMULATED, what + " (admin rule: " + r.describe() + ")");
        });
    }

    private Booking reserveFlight(Booking booking, FailureRuleService.ActiveRules rules) {
        failIfRule(rules.match(FailureRuleType.FLIGHT, booking.getFlightId()),
                "Simulated failure at flight reservation, flight-service was not called");
        ReservationResponse r = callStep("Flight reservation",
                () -> flightClient.reserve(booking.getFlightId(), new ReserveRequest(booking.getId())));
        if (r == null || r.reservationId() == null) {
            throw new SagaStepFailedException(FailureType.TECHNICAL, "Flight reservation failed: no reservation id returned");
        }
        booking.flightReserved(r.reservationId());
        booking.addStep(StepName.FLIGHT, StepAction.EXECUTE, StepOutcome.SUCCESS, null,
                "Seat reserved (reservation " + r.reservationId() + ")");
        log.info("Booking {}: flight reserved (reservation {})", booking.getId(), r.reservationId());
        return bookingRepository.save(booking);
    }

    private Booking reserveHotel(Booking booking, FailureRuleService.ActiveRules rules) {
        failIfRule(rules.match(FailureRuleType.HOTEL, booking.getHotelId()),
                "Simulated failure at hotel reservation, hotel-service was not called");
        ReservationResponse r = callStep("Hotel reservation",
                () -> hotelClient.reserve(booking.getHotelId(), new ReserveRequest(booking.getId())));
        if (r == null || r.reservationId() == null) {
            throw new SagaStepFailedException(FailureType.TECHNICAL, "Hotel reservation failed: no reservation id returned");
        }
        booking.hotelReserved(r.reservationId());
        booking.addStep(StepName.HOTEL, StepAction.EXECUTE, StepOutcome.SUCCESS, null,
                "Room reserved (reservation " + r.reservationId() + ")");
        log.info("Booking {}: hotel reserved (reservation {})", booking.getId(), r.reservationId());
        return bookingRepository.save(booking);
    }

    private Booking pay(Booking booking, String card, FailureRuleService.ActiveRules rules) {
        failIfRule(rules.match(FailureRuleType.PAYMENT_DECLINE, null),
                "Simulated payment decline, payment-service was not called");
        PaymentResponse p = callStep("Payment",
                () -> paymentClient.pay(new PaymentRequest(booking.getId(), booking.getTotalAmount(), card,
                        booking.getPaymentMethod(), booking.getOwnerId(), booking.getOwnerUsername())));
        if (p == null || p.paymentId() == null) {
            throw new SagaStepFailedException(FailureType.TECHNICAL, "Payment failed: no payment id returned");
        }
        booking.paymentRecorded(p.paymentId(), p.reference(), p.status());
        Booking saved = bookingRepository.save(booking);
        // HTTP 200 is not enough: only status SUCCESS in the body means the money was taken.
        if (!p.isSuccess()) {
            String reason = p.failureReason() != null ? p.failureReason() : "status " + p.status();
            throw new SagaStepFailedException(FailureType.BUSINESS, "Payment declined: " + reason);
        }
        String from = saved.getPaymentMethod() == PaymentMethod.WALLET ? " from wallet" : "";
        saved.addStep(StepName.PAYMENT, StepAction.EXECUTE, StepOutcome.SUCCESS, null,
                "Charged " + saved.getTotalAmount() + from + " (" + paymentLabel(saved) + ")");
        log.info("Booking {}: payment {} succeeded", saved.getId(), p.paymentId());
        return bookingRepository.save(saved);
    }

    /** "PAY-7KX2M9QD", or "payment 33" if payment-service sent no reference. */
    static String paymentLabel(Booking b) {
        return b.getPaymentReference() != null ? b.getPaymentReference() : "payment " + b.getPaymentId();
    }

    /** Runs one forward call. No retry: reserve and pay are not idempotent. */
    private <T> T callStep(String stepName, Supplier<T> call) {
        try {
            return call.get();
        } catch (FeignException e) {
            FailureType type = RemoteErrors.classify(e);
            throw new SagaStepFailedException(type, stepName + " failed ("
                    + type.name().toLowerCase() + "): " + RemoteErrors.describe(e));
        }
    }

    // ---------- compensation ----------

    /**
     * Logs the failed step and the forward steps that will not run, then undoes completed steps
     * in reverse order. One failed action does not stop the others.
     */
    private Booking compensate(Booking booking, StepName failedStep, FailureType type, String reason) {
        log.warn("Booking {}: {} failure at {}, compensating: {}", booking.getId(), type, failedStep, reason);
        booking.addStep(failedStep, StepAction.EXECUTE, StepOutcome.FAILED, type, reason);
        StepName[] all = StepName.values();
        for (int i = failedStep.ordinal() + 1; i < all.length; i++) {
            booking.addStep(all[i], StepAction.EXECUTE, StepOutcome.SKIPPED, null,
                    "Not run: " + failedStep.label().toLowerCase() + " failed");
        }
        booking.startCompensation(type, reason);
        booking = bookingRepository.save(booking);

        boolean allOk = true;
        // Walk back from the failed step. CONFIRM has nothing to undo.
        for (int i = Math.min(failedStep.ordinal(), StepName.PAYMENT.ordinal()); i >= 0; i--) {
            allOk &= undo(booking, all[i]);
            booking = bookingRepository.save(booking);
        }

        booking.fail(allOk);
        booking = bookingRepository.save(booking);
        if (allOk) {
            log.info("Booking {}: FAILED, compensation complete", booking.getId());
        } else {
            log.error("Booking {}: FAILED, COMPENSATION INCOMPLETE - manual action needed. "
                            + "flightReservationId={}, hotelReservationId={}, paymentId={}, log=[{}]",
                    booking.getId(), booking.getFlightReservationId(), booking.getHotelReservationId(),
                    booking.isPaid() ? booking.getPaymentId() : null, booking.getCompensationLog());
        }
        eventPublisher.publish(booking);
        return booking;
    }

    /** Undoes one step if it took effect; otherwise logs it as SKIPPED. @return false only if an undo call failed. */
    private boolean undo(Booking booking, StepName step) {
        switch (step) {
            case PAYMENT -> {
                if (booking.isPaid()) {
                    Long id = booking.getPaymentId();
                    return record(booking, step, "refund " + paymentLabel(booking), () -> paymentClient.refund(id));
                }
                booking.addStep(step, StepAction.COMPENSATE, StepOutcome.SKIPPED, null, "No money was taken: nothing to refund");
            }
            case HOTEL -> {
                Long id = booking.getHotelReservationId();
                if (id != null) {
                    return record(booking, step, "release hotel reservation " + id, () -> hotelClient.release(id));
                }
                booking.addStep(step, StepAction.COMPENSATE, StepOutcome.SKIPPED, null, "No room was reserved: nothing to release");
            }
            case FLIGHT -> {
                Long id = booking.getFlightReservationId();
                if (id != null) {
                    return record(booking, step, "release flight reservation " + id, () -> flightClient.release(id));
                }
                booking.addStep(step, StepAction.COMPENSATE, StepOutcome.SKIPPED, null, "No seat was reserved: nothing to release");
            }
            default -> { /* CONFIRM: nothing to undo */ }
        }
        return true;
    }

    private boolean record(Booking booking, StepName step, String action, Runnable call) {
        String error = compensationRunner.run("Booking " + booking.getId() + ": " + action, call);
        booking.appendCompensationLog(action + (error == null ? ": OK" : ": FAILED (" + error + ")"));
        String text = Character.toUpperCase(action.charAt(0)) + action.substring(1);
        booking.addStep(step, StepAction.COMPENSATE, error == null ? StepOutcome.SUCCESS : StepOutcome.FAILED, null,
                error == null ? text : text + " failed: " + error);
        return error == null;
    }

    // ---------- validation and lookup (before any booking exists) ----------

    /** @return the card number with spaces and hyphens removed, or null when paying from the wallet. */
    private String validate(BookingRequest request) {
        if (request == null) {
            throw new BadRequestException("Request body is required");
        }
        if (request.flightId() == null || request.flightId() <= 0) {
            throw new BadRequestException("flightId is required and must be positive");
        }
        if (request.hotelId() == null || request.hotelId() <= 0) {
            throw new BadRequestException("hotelId is required and must be positive");
        }
        if (request.method() == PaymentMethod.WALLET) {
            if (request.cardNumber() != null && !request.cardNumber().isBlank()) {
                throw new BadRequestException("cardNumber must be left out when paying from the wallet");
            }
            return null;
        }
        if (request.cardNumber() == null || request.cardNumber().isBlank()) {
            throw new BadRequestException("cardNumber is required");
        }
        if (request.simulateFailureAt() != null) {
            throw new BadRequestException("simulateFailureAt is no longer supported: failures are set by an admin");
        }
        String card = request.cardNumber().replaceAll("[\\s-]", "");
        if (!CARD_DIGITS.matcher(card).matches()) {
            throw new BadRequestException("cardNumber must be 12 to 19 digits");
        }
        return card;
    }

    /** 404 from the lookup becomes our 404; any other failure (down, timeout, 5xx) becomes 503. */
    private <T> T lookup(String serviceName, String what, Supplier<T> call) {
        T result;
        try {
            result = call.get();
        } catch (FeignException.NotFound e) {
            throw new NotFoundException(what + " not found");
        } catch (FeignException e) {
            log.warn("Lookup of {} failed: {}", what, RemoteErrors.describe(e));
            throw new ServiceUnavailableException(serviceName + " is unavailable");
        }
        if (result == null) {
            throw new ServiceUnavailableException(serviceName + " returned no data");
        }
        return result;
    }

    public List<Booking> findOwnedBy(CurrentUser user) {
        return bookingRepository.findByOwnerIdOrderByIdDesc(user.id());
    }

    /** 404 (not 403) for someone else's booking, so a user cannot probe which ids exist. */
    public Booking findOwned(Long id, CurrentUser user) {
        return bookingRepository.findByIdAndOwnerId(id, user.id())
                .orElseThrow(() -> new NotFoundException("Booking " + id + " not found"));
    }

    public List<Booking> findAll() {
        return bookingRepository.findAllByOrderByIdDesc();
    }

    public Booking findById(Long id) {
        return bookingRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Booking " + id + " not found"));
    }
}
