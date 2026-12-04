package com.tripsaga.payment;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fills the new columns of payment rows written before this version (existing MySQL databases):
 * a reference PAY-L{id} ("L" for legacy) and method CARD where it was empty. Safe to run on every
 * start: only rows still missing a value are touched. Legacy rows keep no owner (user_id) for card
 * payments, so they show only in the admin view.
 */
@Component
public class PaymentBackfill implements ApplicationRunner {

    private final PaymentRepository payments;

    public PaymentBackfill(PaymentRepository payments) {
        this.payments = payments;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        payments.fillMethod();
        for (Payment p : payments.findByReferenceIsNull()) {
            payments.setReference(p.getId(), "PAY-L" + p.getId());
        }
    }
}
