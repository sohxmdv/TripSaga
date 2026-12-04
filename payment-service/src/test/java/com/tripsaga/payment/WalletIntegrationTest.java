package com.tripsaga.payment;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Demo wallet on in-memory H2. Every new wallet starts at 1000.00 here; each test uses its own
 * user id, so tests do not share balances.
 */
@SpringBootTest(properties = "tripsaga.wallet.start-balance=1000")
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class WalletIntegrationTest {

    private static final AtomicLong NEXT_USER = new AtomicLong(1000);

    @Autowired private MockMvc mockMvc;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private WalletRepository walletRepository;
    @Autowired private WalletEntryRepository entryRepository;
    @Autowired private PaymentService paymentService;

    private static final AtomicLong NEXT_BOOKING = new AtomicLong(500_000);

    private static long newUser() {
        return NEXT_USER.incrementAndGet();
    }

    private String payWallet(long userId, String amount) throws Exception {
        return mockMvc.perform(post("/payments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + NEXT_BOOKING.incrementAndGet() + ",\"amount\":" + amount + ",\"method\":\"WALLET\",\"userId\":" + userId + "}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private BigDecimal balance(long userId) {
        return walletRepository.findById(userId).orElseThrow().getBalance();
    }

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

    @Test
    void newWalletStartsWithTheConfiguredBalance() throws Exception {
        long u = newUser();
        mockMvc.perform(get("/wallets/" + u))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(u))
                .andExpect(jsonPath("$.balance").value(1000.0))
                .andExpect(jsonPath("$.entries.length()").value(0));
    }

    @Test
    void walletPayment_debitsBalance_andRecordsOneDebit() throws Exception {
        long u = newUser();
        String json = payWallet(u, "250.50");
        assertEquals("SUCCESS", JsonPath.read(json, "$.status"));
        long paymentId = ((Number) JsonPath.read(json, "$.paymentId")).longValue();

        assertMoney("749.50", balance(u));
        Payment p = paymentRepository.findById(paymentId).orElseThrow();
        assertEquals(PaymentMethod.WALLET, p.getMethod());
        assertEquals(u, p.getUserId());
        assertNull(p.getCardLast4());
        List<WalletEntry> entries = entryRepository.findByPaymentId(paymentId);
        assertEquals(1, entries.size());
        assertEquals(WalletEntry.Type.DEBIT, entries.get(0).getType());
    }

    @Test
    void insufficientBalance_isDeclinedWithHttp200_andNothingMoves() throws Exception {
        long u = newUser();
        String json = payWallet(u, "1000.01");
        assertEquals("FAILED", JsonPath.read(json, "$.status"));
        assertEquals("Insufficient balance", JsonPath.read(json, "$.failureReason"));
        long paymentId = ((Number) JsonPath.read(json, "$.paymentId")).longValue();
        assertMoney("1000.00", balance(u));
        assertEquals(0, entryRepository.findByPaymentId(paymentId).size());
    }

    @Test
    void exactBalance_canBeSpent() throws Exception {
        long u = newUser();
        assertEquals("SUCCESS", JsonPath.read(payWallet(u, "1000.00"), "$.status"));
        assertMoney("0.00", balance(u));
        assertEquals("FAILED", JsonPath.read(payWallet(u, "0.01"), "$.status"));
    }

    @Test
    void refund_creditsTheWalletOnce_evenWhenRetried() throws Exception {
        long u = newUser();
        long paymentId = ((Number) JsonPath.read(payWallet(u, "400"), "$.paymentId")).longValue();
        assertMoney("600.00", balance(u));

        mockMvc.perform(post("/payments/{id}/refunds", paymentId)).andExpect(status().isCreated());
        assertMoney("1000.00", balance(u));
        mockMvc.perform(post("/payments/{id}/refunds", paymentId)).andExpect(status().isOk());
        mockMvc.perform(post("/payments/{id}/refunds", paymentId)).andExpect(status().isOk());
        assertMoney("1000.00", balance(u));

        List<WalletEntry> entries = entryRepository.findByPaymentId(paymentId);
        assertEquals(2, entries.size(), "one DEBIT and one REFUND_CREDIT");
        assertEquals(1, entries.stream().filter(e -> e.getType() == WalletEntry.Type.REFUND_CREDIT).count());
        mockMvc.perform(get("/wallets/" + u))
                .andExpect(jsonPath("$.entries[0].type").value("REFUND_CREDIT"))
                .andExpect(jsonPath("$.entries[1].type").value("DEBIT"));
    }

    @Test
    void cardRefund_doesNotTouchAnyWallet() throws Exception {
        long before = entryRepository.count();
        String json = mockMvc.perform(post("/payments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + NEXT_BOOKING.incrementAndGet() + ",\"amount\":10,\"cardNumber\":\"4111111111111111\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long paymentId = ((Number) JsonPath.read(json, "$.paymentId")).longValue();
        assertEquals(PaymentMethod.CARD, paymentRepository.findById(paymentId).orElseThrow().getMethod());
        mockMvc.perform(post("/payments/{id}/refunds", paymentId)).andExpect(status().isCreated());
        assertEquals(before, entryRepository.count());
    }

    @Test
    void walletPayment_withoutUserId_is400() throws Exception {
        mockMvc.perform(post("/payments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":1,\"amount\":10,\"method\":\"WALLET\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void concurrentDebits_neverOverdraw() throws Exception {
        long u = newUser();
        walletRepository.findById(u); // not created yet: the first payment creates it
        int threads = 8;               // 8 x 300 = 2400 requested from 1000: at most 3 can succeed
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<PaymentStatus>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                start.await();
                return paymentService.process(new PaymentRequest(NEXT_BOOKING.incrementAndGet(), new BigDecimal("300"), null, PaymentMethod.WALLET, u)).getStatus();
            }));
        }
        start.countDown();
        int ok = 0;
        for (Future<PaymentStatus> f : results) {
            if (f.get(30, TimeUnit.SECONDS) == PaymentStatus.SUCCESS) ok++;
        }
        pool.shutdown();
        assertEquals(3, ok);
        assertMoney("100.00", balance(u));
    }

    @Test
    void reset_restoresTheStartBalance() throws Exception {
        long u = newUser();
        payWallet(u, "999");
        mockMvc.perform(post("/wallets/" + u + "/reset"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(1000.0));
    }
}
