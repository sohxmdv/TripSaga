package com.tripsaga.payment;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Refund (compensation) tests. Runs the real application on in-memory H2 (profile "h2").
 * Every test creates its own payment, so tests do not depend on each other.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class RefundIntegrationTest {

    private static final String GOOD_CARD = "4111111111111111";
    private static final String DECLINED_CARD = "4111111111110000";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private RefundRepository refundRepository;

    @Autowired
    private RefundService refundService;

    // ---------- helpers ----------

    /** Makes a payment through the real endpoint (expects HTTP 200) and returns its id. */
    private long charge(long bookingId, String amount, String card) throws Exception {
        String body = mockMvc.perform(post("/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + bookingId + ",\"amount\":" + amount
                                + ",\"cardNumber\":\"" + card + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.paymentId")).longValue();
    }

    private ResultActions requestRefund(long paymentId) throws Exception {
        return mockMvc.perform(post("/payments/{id}/refunds", paymentId));
    }

    private PaymentStatus paymentStatus(long paymentId) {
        return paymentRepository.findById(paymentId).orElseThrow().getStatus();
    }

    private long refundRowsFor(long paymentId) {
        return refundRepository.findAll().stream()
                .filter(r -> r.getPaymentId().equals(paymentId))
                .count();
    }

    // ---------- successful refund ----------

    @Test
    void refundOfSuccessfulPaymentCompletes() throws Exception {
        long paymentId = charge(5001, "1234.50", GOOD_CARD);
        assertEquals(PaymentStatus.SUCCESS, paymentStatus(paymentId));

        String body = requestRefund(paymentId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andReturn().getResponse().getContentAsString();

        // the response matches what was stored
        Refund stored = refundRepository.findByPaymentId(paymentId).orElseThrow();
        assertEquals(stored.getId(), ((Number) JsonPath.read(body, "$.refundId")).longValue());
        assertEquals(paymentId, ((Number) JsonPath.read(body, "$.paymentId")).longValue());
        assertEquals(RefundStatus.COMPLETED, stored.getStatus());
        assertEquals(0, new BigDecimal("1234.50").compareTo(stored.getAmount()), "full amount is refunded");
        assertEquals(PaymentStatus.REFUNDED, paymentStatus(paymentId));
        assertEquals(1, refundRowsFor(paymentId));
    }

    @Test
    void refundingOnePaymentLeavesOtherPaymentsAlone() throws Exception {
        long refunded = charge(5002, "100", GOOD_CARD);
        long untouched = charge(5003, "200", GOOD_CARD);

        requestRefund(refunded).andExpect(status().isCreated());

        assertEquals(PaymentStatus.REFUNDED, paymentStatus(refunded));
        assertEquals(PaymentStatus.SUCCESS, paymentStatus(untouched));
        assertEquals(0, refundRowsFor(untouched));
    }

    // ---------- duplicate refund: idempotent ----------

    @Test
    void secondRefundRequestReturnsTheSameRefundAndDoesNotRefundAgain() throws Exception {
        long paymentId = charge(5010, "500.00", GOOD_CARD);

        String first = requestRefund(paymentId)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String second = requestRefund(paymentId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andReturn().getResponse().getContentAsString();
        String third = requestRefund(paymentId)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        long firstId = ((Number) JsonPath.read(first, "$.refundId")).longValue();
        assertEquals(firstId, ((Number) JsonPath.read(second, "$.refundId")).longValue());
        assertEquals(firstId, ((Number) JsonPath.read(third, "$.refundId")).longValue());
        assertEquals(1, refundRowsFor(paymentId), "repeated requests must not create more refunds");
        assertEquals(PaymentStatus.REFUNDED, paymentStatus(paymentId));
    }

    @Test
    void simultaneousRefundRequestsCreateOnlyOneRefund() throws Exception {
        long paymentId = charge(5011, "750.00", GOOD_CARD);
        int attempts = 8;

        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<RefundOutcome>> results = new ArrayList<>();
        for (int i = 0; i < attempts; i++) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    return refundService.refund(paymentId);
                } catch (Exception e) {
                    return null; // a request that did not get an answer; it must not have refunded anything
                }
            }));
        }
        start.countDown();

        int created = 0;
        int answered = 0;
        Set<Long> refundIds = new HashSet<>();
        for (Future<RefundOutcome> result : results) {
            RefundOutcome outcome = result.get(30, TimeUnit.SECONDS);
            if (outcome != null) {
                answered++;
                refundIds.add(outcome.refund().getId());
                if (outcome.created()) {
                    created++;
                }
            }
        }
        pool.shutdown();

        assertEquals(1, created, "exactly one request performs the refund");
        assertTrue(answered >= 1);
        assertEquals(1, refundIds.size(), "every answered request must see the same refund");
        assertEquals(1, refundRowsFor(paymentId), "only one refund row may exist");
        assertEquals(PaymentStatus.REFUNDED, paymentStatus(paymentId));
    }

    // ---------- invalid payment id ----------

    @Test
    void refundOfUnknownPaymentIs404() throws Exception {
        long refundsBefore = refundRepository.count();

        requestRefund(999999)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Payment 999999 not found"));

        assertEquals(refundsBefore, refundRepository.count());
    }

    @Test
    void nonNumericPaymentIdIs400() throws Exception {
        mockMvc.perform(post("/payments/{id}/refunds", "abc"))
                .andExpect(status().isBadRequest());
    }

    // ---------- refund of a failed payment ----------

    @Test
    void refundOfDeclinedPaymentIs409AndCreatesNothing() throws Exception {
        long paymentId = charge(5020, "300.00", DECLINED_CARD);
        assertEquals(PaymentStatus.FAILED, paymentStatus(paymentId));

        requestRefund(paymentId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "Payment " + paymentId + " failed, so there is nothing to refund"));

        assertEquals(PaymentStatus.FAILED, paymentStatus(paymentId), "a failed payment stays FAILED");
        assertEquals(0, refundRowsFor(paymentId));
    }

    @Test
    void refundOfInvalidCardPaymentIs409() throws Exception {
        long paymentId = charge(5021, "300.00", "1234");
        assertEquals(PaymentStatus.FAILED, paymentStatus(paymentId));

        requestRefund(paymentId).andExpect(status().isConflict());

        assertEquals(0, refundRowsFor(paymentId));
    }
}
