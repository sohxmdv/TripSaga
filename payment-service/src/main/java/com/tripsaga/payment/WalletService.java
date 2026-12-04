package com.tripsaga.payment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * Demo wallets. A wallet is created on first use with the configured start balance.
 * Debit and credit are called from inside the payment and refund transactions, so the balance
 * change and the payment/refund record are committed together or not at all.
 */
@Service
public class WalletService {

    private final WalletRepository wallets;
    private final WalletEntryRepository entries;
    private final BigDecimal startBalance;
    private final TransactionTemplate newTransaction;

    public WalletService(WalletRepository wallets, WalletEntryRepository entries, PlatformTransactionManager txManager,
                         @Value("${tripsaga.wallet.start-balance:20000}") BigDecimal startBalance) {
        this.wallets = wallets;
        this.entries = entries;
        this.startBalance = startBalance.setScale(2, RoundingMode.HALF_UP);
        this.newTransaction = new TransactionTemplate(txManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Creates the wallet if it does not exist yet, in its own transaction, so a creation race
     * between two first requests cannot roll back the caller's payment transaction.
     */
    public Wallet ensure(Long userId) {
        return wallets.findById(userId).orElseGet(() -> {
            try {
                return newTransaction.execute(tx -> wallets.saveAndFlush(new Wallet(userId, startBalance)));
            } catch (DataIntegrityViolationException alreadyCreated) {
                return wallets.findById(userId).orElseThrow();
            }
        });
    }

    /** Must run inside the payment transaction. @return true if the balance covered the amount and was debited. */
    boolean tryDebit(Long userId, BigDecimal amount) {
        return wallets.debit(userId, amount, LocalDateTime.now()) == 1;
    }

    /** Records the debit against the payment it paid for, in the same transaction as tryDebit. */
    void recordDebit(Long userId, BigDecimal amount, Long paymentId) {
        entries.save(new WalletEntry(userId, WalletEntry.Type.DEBIT, amount, paymentId, wallets.balanceOf(userId)));
    }

    /** Must run inside the refund transaction, only for the call that created the refund. */
    void creditRefund(Long userId, BigDecimal amount, Long paymentId) {
        if (wallets.credit(userId, amount, LocalDateTime.now()) != 1) {
            throw new IllegalStateException("No wallet for user " + userId + " to credit payment " + paymentId);
        }
        entries.save(new WalletEntry(userId, WalletEntry.Type.REFUND_CREDIT, amount, paymentId, wallets.balanceOf(userId)));
    }

    public record WalletView(Long userId, BigDecimal balance, java.util.List<Entry> entries) {
        public record Entry(WalletEntry.Type type, BigDecimal amount, Long paymentId, LocalDateTime createdAt) {
        }
    }

    public WalletView view(Long userId) {
        Wallet w = ensure(userId);
        return new WalletView(w.getUserId(), w.getBalance(), entries.findTop10ByUserIdOrderByIdDesc(userId).stream()
                .map(e -> new WalletView.Entry(e.getType(), e.getAmount(), e.getPaymentId(), e.getCreatedAt()))
                .toList());
    }

    /** Demo helper: puts the balance back to the start amount. History entries are kept. */
    @org.springframework.transaction.annotation.Transactional
    public WalletView reset(Long userId) {
        ensure(userId);
        wallets.setBalance(userId, startBalance, LocalDateTime.now());
        wallets.markReset(userId, LocalDateTime.now());
        return view(userId);
    }
}
