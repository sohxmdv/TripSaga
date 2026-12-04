package com.tripsaga.payment;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/**
 * Mock payment processing. There is no real payment gateway.
 *
 * Rules:
 * - A missing or impossible field (no bookingId, amount not above zero, no card number) is a
 *   bad request: HTTP 400, nothing is stored.
 * - A card number that is not 12 to 19 digits (spaces and hyphens are ignored) is declined with
 *   the reason "Invalid card number".
 * - A card number ending in 0000 is always declined with the reason "Card declined". This makes
 *   the payment-failure demo repeatable.
 * - Every other card succeeds.
 *
 * A decline is a normal business outcome. It is returned as a normal response with status
 * FAILED (HTTP 200), so the caller can tell it apart from a technical failure.
 */
@Service
public class PaymentService {

    static final String DECLINE_SUFFIX = "0000";
    static final String REASON_DECLINED = "Card declined";
    static final String REASON_INVALID_CARD = "Invalid card number";

    /** Largest amount that fits the DECIMAL(10,2) column. */
    static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999.99");

    private static final Pattern CARD_DIGITS = Pattern.compile("\\d{12,19}");

    private final PaymentRepository paymentRepository;

    public PaymentService(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @Transactional
    public Payment process(PaymentRequest request) {
        if (request.bookingId() == null) {
            throw new BadRequestException("bookingId is required");
        }
        if (request.amount() == null) {
            throw new BadRequestException("amount is required");
        }
        BigDecimal amount = request.amount().setScale(2, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) {
            throw new BadRequestException("amount must be greater than zero");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new BadRequestException("amount is too large");
        }
        if (request.cardNumber() == null || request.cardNumber().isBlank()) {
            throw new BadRequestException("cardNumber is required");
        }

        String card = request.cardNumber().replaceAll("[\\s-]", "");
        if (!CARD_DIGITS.matcher(card).matches()) {
            return paymentRepository.save(new Payment(
                    request.bookingId(), amount, null, PaymentStatus.FAILED, REASON_INVALID_CARD));
        }

        String lastFour = card.substring(card.length() - 4);
        if (DECLINE_SUFFIX.equals(lastFour)) {
            return paymentRepository.save(new Payment(
                    request.bookingId(), amount, lastFour, PaymentStatus.FAILED, REASON_DECLINED));
        }
        return paymentRepository.save(new Payment(
                request.bookingId(), amount, lastFour, PaymentStatus.SUCCESS, null));
    }
}
