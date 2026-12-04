package com.tripsaga.payment;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** One successful charge per booking: repeats, races, declines, refunds; history and references. */
@SpringBootTest(properties = "tripsaga.wallet.start-balance=1000")
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class PaymentIdempotencyTest {

    private static final AtomicLong IDS = new AtomicLong(900_000);

    @Autowired private MockMvc mockMvc;
    @Autowired private PaymentService paymentService;
    @Autowired private RefundService refundService;
    @Autowired private PaymentRepository payments;
    @Autowired private PaymentEventRepository events;
    @Autowired private WalletRepository wallets;
    @Autowired private WalletEntryRepository walletEntries;
    @Autowired private JdbcTemplate jdbc;

    private static long next() {
        return IDS.incrementAndGet();
    }

    private static PaymentRequest card(long booking, String amount, String number) {
        return new PaymentRequest(booking, new BigDecimal(amount), number, PaymentMethod.CARD, 7L, "maya");
    }

    private static PaymentRequest wallet(long booking, String amount, long user) {
        return new PaymentRequest(booking, new BigDecimal(amount), null, PaymentMethod.WALLET, user, "maya");
    }

    private long chargedRows(long booking) {
        return payments.findAll().stream().filter(p -> p.getBookingId() == booking && p.getStatus() != PaymentStatus.FAILED).count();
    }

    private BigDecimal balance(long user) {
        return wallets.findById(user).orElseThrow().getBalance();
    }

    @Test
    void repeatedCardRequest_returnsTheSameCharge() throws Exception {
        long b = next();
        String body = "{\"bookingId\":" + b + ",\"amount\":250,\"cardNumber\":\"4111111111111111\",\"userId\":7}";
        String first = mockMvc.perform(post("/payments").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.replayed").value(false))
                .andReturn().getResponse().getContentAsString();
        String second = mockMvc.perform(post("/payments").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.replayed").value(true))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andReturn().getResponse().getContentAsString();
        assertEquals((Object) JsonPath.read(first, "$.paymentId"), JsonPath.read(second, "$.paymentId"));
        assertEquals((Object) JsonPath.read(first, "$.reference"), JsonPath.read(second, "$.reference"));
        assertTrue(((String) JsonPath.read(first, "$.reference")).matches("PAY-[A-Z2-9]{8}"));
        assertEquals(1, chargedRows(b));
    }

    @Test
    void repeatedWalletRequest_debitsOnce() {
        long b = next(), u = next();
        Payment p1 = paymentService.process(wallet(b, "300", u));
        Payment p2 = paymentService.process(wallet(b, "300", u));
        assertEquals(p1.getId(), p2.getId());
        assertTrue(p2.isReplayed());
        assertEquals(0, new BigDecimal("700").compareTo(balance(u)));
        assertEquals(1, walletEntries.findByPaymentId(p1.getId()).size());
    }

    @Test
    void simultaneousCardRequests_chargeOnce() throws Exception {
        long b = next();
        Set<Long> ids = race(8, () -> paymentService.process(card(b, "99.90", "4111111111111111")).getId());
        assertEquals(1, ids.size(), "every caller gets the same payment");
        assertEquals(1, chargedRows(b));
    }

    @Test
    void simultaneousWalletRequests_debitOnce_andLosersAreRolledBack() throws Exception {
        long b = next(), u = next();
        Set<Long> ids = race(8, () -> paymentService.process(wallet(b, "150", u)).getId());
        assertEquals(1, ids.size());
        assertEquals(1, chargedRows(b));
        assertEquals(0, new BigDecimal("850").compareTo(balance(u)), "debited exactly once");
        assertEquals(1, walletEntries.findTop200ByUserIdOrderByIdDesc(u).size());
    }

    @Test
    void declinedAttempts_doNotBlockALaterCharge() {
        long b = next();
        Payment declined = paymentService.process(card(b, "50", "4111111111110000"));
        assertEquals(PaymentStatus.FAILED, declined.getStatus());
        Payment again = paymentService.process(card(b, "50", "4111111111110000"));
        assertFalse(again.isReplayed(), "a decline is not a charge: the next attempt is processed");
        Payment ok = paymentService.process(card(b, "50", "4111111111111111"));
        assertEquals(PaymentStatus.SUCCESS, ok.getStatus());
        assertFalse(ok.isReplayed());
        assertEquals(1, chargedRows(b));
    }

    @Test
    void afterARefund_theBookingIsNeverChargedAgain() {
        long b = next(), u = next();
        Payment p = paymentService.process(wallet(b, "200", u));
        refundService.refund(p.getId());
        assertEquals(0, new BigDecimal("1000").compareTo(balance(u)));
        Payment again = paymentService.process(wallet(b, "200", u));
        assertEquals(p.getId(), again.getId());
        assertEquals(PaymentStatus.REFUNDED, again.getStatus());
        assertTrue(again.isReplayed());
        assertEquals(0, new BigDecimal("1000").compareTo(balance(u)), "no new debit");
    }

    @Test
    void aDifferentAmountOrMethodForAChargedBooking_is409() throws Exception {
        long b = next();
        paymentService.process(card(b, "120", "4111111111111111"));
        mockMvc.perform(post("/payments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + b + ",\"amount\":121,\"cardNumber\":\"4111111111111111\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/payments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + b + ",\"amount\":120,\"method\":\"WALLET\",\"userId\":5}"))
                .andExpect(status().isConflict());
        assertEquals(1, chargedRows(b));
    }

    @Test
    void history_recordsChargedThenRefunded_andDeclined() {
        Payment ok = paymentService.process(card(next(), "80", "4111111111111111"));
        refundService.refund(ok.getId());
        refundService.refund(ok.getId()); // retried: no second event
        List<PaymentEvent> h = events.findByPaymentIdOrderByIdAsc(ok.getId());
        assertEquals(List.of(PaymentEvent.Type.CHARGED, PaymentEvent.Type.REFUNDED), h.stream().map(PaymentEvent::getType).toList());
        Payment stored = payments.findById(ok.getId()).orElseThrow();
        assertTrue(!stored.getUpdatedAt().isBefore(stored.getCreatedAt()));

        Payment no = paymentService.process(card(next(), "80", "4111111111110000"));
        assertEquals(List.of(PaymentEvent.Type.DECLINED),
                events.findByPaymentIdOrderByIdAsc(no.getId()).stream().map(PaymentEvent::getType).toList());
    }

    @Test
    void theFullCardNumberIsStoredNowhere() {
        paymentService.process(card(next(), "10", "4242 4242 4242 4242"));
        for (String table : List.of("payment", "payment_event", "refund", "wallet_entry")) {
            for (Map<String, Object> row : jdbc.queryForList("SELECT * FROM " + table)) {
                for (Object v : row.values()) {
                    assertFalse(String.valueOf(v).replaceAll("\\D", "").contains("424242424242"), table + ": " + v);
                }
            }
        }
    }

    private static <T> Set<T> race(int n, Callable<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> fs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            fs.add(pool.submit(() -> { start.await(); return task.call(); }));
        }
        start.countDown();
        Set<T> out = new HashSet<>();
        for (Future<T> f : fs) out.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdown();
        return out;
    }
}
