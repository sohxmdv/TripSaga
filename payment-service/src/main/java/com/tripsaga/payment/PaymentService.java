package com.tripsaga.payment;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Mock payment processing. There is no real payment gateway and no real money moves.
 *
 * Mock rules (unchanged):
 * - A missing or impossible field is a bad request: HTTP 400, nothing is stored.
 * - A card number that is not 12 to 19 digits (spaces and hyphens ignored) is declined: "Invalid card number".
 * - A card number ending in 0000 is declined: "Card declined".
 * - WALLET: debited in the same transaction; a balance that does not cover the amount is declined
 *   with "Insufficient balance" and no money moves.
 * - Every other request succeeds. A decline is a normal outcome (HTTP 200, status FAILED).
 *
 * Idempotency: at most ONE successful charge per booking, for card and wallet alike.
 * - If the booking already has a successful charge (SUCCESS, or REFUNDED since), the request is not
 *   charged again: that same payment is returned (replayed = true). A refunded booking is therefore
 *   never charged a second time.
 * - A repeat with a different amount or method is refused with 409: it cannot be "the same" request.
 * - Declined attempts do not count: a later attempt for the same booking is processed normally.
 * - Simultaneous requests: charged_booking_id is UNIQUE, so only one charge can commit. The loser's
 *   whole transaction, including any wallet debit, is rolled back and it returns the winner's payment.
 */
@Service
public class PaymentService {

    static final String DECLINE_SUFFIX = "0000";
    static final String REASON_DECLINED = "Card declined";
    static final String REASON_INVALID_CARD = "Invalid card number";
    static final String REASON_INSUFFICIENT = "Insufficient balance";

    /** Largest amount that fits the DECIMAL(10,2) column. */
    static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999.99");

    private static final Pattern CARD_DIGITS = Pattern.compile("\\d{12,19}");

    private final PaymentRepository paymentRepository;
    private final PaymentEventRepository events;
    private final WalletService walletService;
    private final TransactionTemplate tx;

    public PaymentService(PaymentRepository paymentRepository, PaymentEventRepository events,
                          WalletService walletService, PlatformTransactionManager txManager) {
        this.paymentRepository = paymentRepository;
        this.events = events;
        this.walletService = walletService;
        this.tx = new TransactionTemplate(txManager);
    }

    public Payment process(PaymentRequest request) {
        BigDecimal amount = validate(request);
        PaymentMethod method = request.methodOrDefault();

        Optional<Payment> existing = paymentRepository.findByChargedBookingId(request.bookingId());
        if (existing.isPresent()) {
            return replay(existing.get(), amount, method);
        }
        try {
            return tx.execute(status -> charge(request, amount, method));
        } catch (DataIntegrityViolationException e) {
            // Lost the race for this booking: everything above was rolled back, including any debit.
            Payment winner = paymentRepository.findByChargedBookingId(request.bookingId()).orElseThrow(() -> e);
            return replay(winner, amount, method);
        }
    }

    private static Payment replay(Payment charged, BigDecimal amount, PaymentMethod method) {
        if (charged.getAmount().compareTo(amount) != 0 || charged.getMethod() != method) {
            throw new ConflictException("Booking " + charged.getBookingId() + " was already charged "
                    + charged.getAmount() + " by " + charged.getMethod() + " (" + charged.getReference()
                    + "); a different charge is refused");
        }
        return charged.asReplay();
    }

    private BigDecimal validate(PaymentRequest request) {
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
        if (request.methodOrDefault() == PaymentMethod.WALLET) {
            if (request.userId() == null || request.userId() <= 0) {
                throw new BadRequestException("userId is required for a WALLET payment");
            }
        } else if (request.cardNumber() == null || request.cardNumber().isBlank()) {
            throw new BadRequestException("cardNumber is required");
        }
        return amount;
    }

    /** Runs in one transaction: debit (wallet), payment row and its first event commit together or not at all. */
    private Payment charge(PaymentRequest r, BigDecimal amount, PaymentMethod method) {
        if (method == PaymentMethod.WALLET) {
            walletService.ensure(r.userId());
            if (!walletService.tryDebit(r.userId(), amount)) {
                return record(Payment.wallet(r, amount, PaymentStatus.FAILED, REASON_INSUFFICIENT), "Wallet balance too low");
            }
            Payment p = record(Payment.wallet(r, amount, PaymentStatus.SUCCESS, null), "Taken from the demo wallet");
            walletService.recordDebit(r.userId(), amount, p.getId());
            return p;
        }
        String card = r.cardNumber().replaceAll("[\\s-]", "");
        if (!CARD_DIGITS.matcher(card).matches()) {
            return record(Payment.card(r, amount, null, PaymentStatus.FAILED, REASON_INVALID_CARD), REASON_INVALID_CARD);
        }
        String lastFour = card.substring(card.length() - 4);
        if (DECLINE_SUFFIX.equals(lastFour)) {
            return record(Payment.card(r, amount, lastFour, PaymentStatus.FAILED, REASON_DECLINED),
                    "Mock rule: cards ending in 0000 are declined");
        }
        return record(Payment.card(r, amount, lastFour, PaymentStatus.SUCCESS, null), "Card ending " + lastFour);
    }

    private Payment record(Payment p, String detail) {
        Payment saved = paymentRepository.save(p); // IDENTITY: inserted now, so a duplicate charge fails here
        events.save(new PaymentEvent(saved.getId(),
                saved.getStatus() == PaymentStatus.SUCCESS ? PaymentEvent.Type.CHARGED : PaymentEvent.Type.DECLINED,
                saved.getAmount(), detail));
        return saved;
    }
}
