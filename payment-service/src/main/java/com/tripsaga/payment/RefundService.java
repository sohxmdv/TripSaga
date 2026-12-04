package com.tripsaga.payment;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Compensation for a successful payment: gives the full amount back.
 *
 * Idempotent: the payment changes from SUCCESS to REFUNDED in ONE conditional SQL statement, and
 * only the caller that makes that change creates the refund record. Any repeated or simultaneous
 * request finds the payment already REFUNDED and gets the existing refund back, so a payment can
 * never be refunded twice. A WALLET payment is credited back in the same transaction, and only by
 * the call that created the refund, so a retried refund credits nothing.
 */
@Service
public class RefundService {

    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final WalletService walletService;
    private final PaymentEventRepository events;

    public RefundService(PaymentRepository paymentRepository, RefundRepository refundRepository,
                         WalletService walletService, PaymentEventRepository events) {
        this.events = events;
        this.paymentRepository = paymentRepository;
        this.refundRepository = refundRepository;
        this.walletService = walletService;
    }

    @Transactional
    public RefundOutcome refund(Long paymentId) {
        // 1. Atomic SUCCESS -> REFUNDED. Exactly one caller can win this.
        if (paymentRepository.markRefunded(paymentId) == 1) {
            Payment payment = paymentRepository.findById(paymentId).orElseThrow();
            Refund refund = refundRepository.save(
                    new Refund(paymentId, payment.getAmount(), RefundStatus.COMPLETED));
            if (payment.getMethod() == PaymentMethod.WALLET) {
                walletService.creditRefund(payment.getUserId(), payment.getAmount(), paymentId);
            }
            events.save(new PaymentEvent(paymentId, PaymentEvent.Type.REFUNDED, payment.getAmount(),
                    payment.getMethod() == PaymentMethod.WALLET ? "Returned to the demo wallet" : "Returned to the card"));
            return new RefundOutcome(refund, true);
        }

        // 2. Nothing changed: the payment does not exist, was already refunded, or never succeeded.
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new NotFoundException("Payment " + paymentId + " not found"));

        if (payment.getStatus() == PaymentStatus.REFUNDED) {
            Refund existing = refundRepository.findByPaymentId(paymentId)
                    .orElseThrow(() -> new IllegalStateException(
                            "Payment " + paymentId + " is REFUNDED but has no refund record"));
            return new RefundOutcome(existing, false);
        }
        if (payment.getStatus() == PaymentStatus.FAILED) {
            throw new NotRefundableException(
                    "Payment " + paymentId + " failed, so there is nothing to refund");
        }
        throw new IllegalStateException(
                "Payment " + paymentId + " has unexpected status " + payment.getStatus());
    }
}
