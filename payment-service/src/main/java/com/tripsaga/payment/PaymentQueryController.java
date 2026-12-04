package com.tripsaga.payment;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Read-only views of payments (through the gateway at /api/me/... and /api/admin/payments...).
 * Ownership comes from the verified token (Caller.userId), never from a request parameter:
 * someone else's payment is a 404, the same as one that does not exist.
 */
@RestController
public class PaymentQueryController {

    static final int LIST_LIMIT = 200;

    private final PaymentRepository payments;
    private final PaymentEventRepository events;
    private final RefundRepository refunds;
    private final WalletService walletService;
    private final WalletEntryRepository walletEntries;

    public PaymentQueryController(PaymentRepository payments, PaymentEventRepository events, RefundRepository refunds,
                                  WalletService walletService, WalletEntryRepository walletEntries) {
        this.payments = payments;
        this.events = events;
        this.refunds = refunds;
        this.walletService = walletService;
        this.walletEntries = walletEntries;
    }

    /** One transaction as shown in lists. Never contains a full card number (none is stored). */
    public record Transaction(Long id, String reference, Long bookingId, Long userId, String username,
                              PaymentMethod method, BigDecimal amount, PaymentStatus status, String cardLast4,
                              String failureReason, LocalDateTime createdAt, LocalDateTime updatedAt) {
        static Transaction of(Payment p) {
            return new Transaction(p.getId(), p.getReference(), p.getBookingId(), p.getUserId(), p.getUsername(),
                    p.getMethod(), p.getAmount(), p.getStatus(), p.getCardLast4(), p.getFailureReason(),
                    p.getCreatedAt(), p.getUpdatedAt());
        }
    }

    public record Event(PaymentEvent.Type type, BigDecimal amount, String detail, LocalDateTime at) {
    }

    public record RefundInfo(Long refundId, BigDecimal amount, LocalDateTime at) {
    }

    /** A receipt: the transaction, its status history in order, and the refund if there was one. */
    public record Receipt(Transaction transaction, List<Event> history, RefundInfo refund) {
    }

    public record LedgerEntry(WalletEntry.Type type, BigDecimal amount, BigDecimal balanceAfter, Long paymentId,
                              String reference, Long bookingId, LocalDateTime at) {
    }

    public record WalletLedger(BigDecimal balance, LocalDateTime lastResetAt, List<LedgerEntry> entries) {
    }

    public record Totals(BigDecimal charged, BigDecimal refunded, BigDecimal net, long count, long charges,
                         long refunds, long declined) {
    }

    public record AdminList(Totals totals, List<Transaction> payments, boolean truncated) {
    }

    // ---------- the caller's own ----------

    @GetMapping("/me/payments")
    public List<Transaction> mine(Caller caller) {
        return payments.findTop200ByUserIdOrderByIdDesc(caller.userId()).stream().map(Transaction::of).toList();
    }

    @GetMapping("/me/payments/{id}")
    public Receipt myReceipt(Caller caller, @PathVariable Long id) {
        Payment p = payments.findById(id)
                .filter(x -> caller.userId().equals(x.getUserId()))
                .orElseThrow(() -> new NotFoundException("Payment " + id + " not found"));
        return receipt(p);
    }

    @GetMapping("/me/wallet")
    public WalletLedger myWallet(Caller caller) {
        Wallet w = walletService.ensure(caller.userId());
        List<WalletEntry> list = walletEntries.findTop200ByUserIdOrderByIdDesc(caller.userId());
        Map<Long, Payment> byId = payments.findAllById(list.stream().map(WalletEntry::getPaymentId).toList())
                .stream().collect(Collectors.toMap(Payment::getId, Function.identity()));
        return new WalletLedger(walletService.view(caller.userId()).balance(), w.getLastResetAt(), list.stream().map(e -> {
            Payment p = byId.get(e.getPaymentId());
            return new LedgerEntry(e.getType(), e.getAmount(), e.getBalanceAfter(), e.getPaymentId(),
                    p == null ? null : p.getReference(), p == null ? null : p.getBookingId(), e.getCreatedAt());
        }).toList());
    }

    // ---------- admin ----------

    /**
     * All payments, newest first (at most 200 listed), with totals over EVERY match:
     * charged = money taken (SUCCESS + REFUNDED), refunded = money given back, net = charged - refunded.
     * Filters are optional; from/to are dates (inclusive) on when the payment was made.
     */
    @GetMapping("/admin/payments")
    public AdminList all(@RequestParam(required = false) PaymentStatus status,
                         @RequestParam(required = false) PaymentMethod method,
                         @RequestParam(required = false) String user,
                         @RequestParam(required = false) Long bookingId,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new BadRequestException("'to' must not be before 'from'");
        }
        List<Payment> found = payments.search(status, method, user == null || user.isBlank() ? null : user.trim(),
                bookingId, from == null ? null : from.atStartOfDay(), to == null ? null : to.plusDays(1).atStartOfDay());
        BigDecimal charged = BigDecimal.ZERO.setScale(2);
        BigDecimal refunded = BigDecimal.ZERO.setScale(2);
        long charges = 0, refundCount = 0, declined = 0;
        for (Payment p : found) {
            switch (p.getStatus()) {
                case SUCCESS -> { charged = charged.add(p.getAmount()); charges++; }
                case REFUNDED -> {
                    charged = charged.add(p.getAmount()); charges++;
                    refunded = refunded.add(p.getAmount()); refundCount++;
                }
                case FAILED -> declined++;
            }
        }
        Totals totals = new Totals(charged, refunded, charged.subtract(refunded), found.size(), charges, refundCount, declined);
        return new AdminList(totals, found.stream().limit(LIST_LIMIT).map(Transaction::of).toList(), found.size() > LIST_LIMIT);
    }

    @GetMapping("/admin/payments/{id}")
    public Receipt anyReceipt(@PathVariable Long id) {
        return receipt(payments.findById(id).orElseThrow(() -> new NotFoundException("Payment " + id + " not found")));
    }

    private Receipt receipt(Payment p) {
        List<Event> history = events.findByPaymentIdOrderByIdAsc(p.getId()).stream()
                .map(e -> new Event(e.getType(), e.getAmount(), e.getDetail(), e.getCreatedAt())).toList();
        RefundInfo refund = refunds.findByPaymentId(p.getId())
                .map(r -> new RefundInfo(r.getId(), r.getAmount(), r.getCreatedAt())).orElse(null);
        return new Receipt(Transaction.of(p), history, refund);
    }
}
