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
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs the real application against an in-memory H2 database (profile "h2").
 * Tests only compare row counts before and after, so they do not depend on each other.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class PaymentServiceIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // ---------- helpers ----------

    /** Posts the JSON, expects HTTP 200 (success AND decline both are 200), returns the body. */
    private String payOk(String json) throws Exception {
        return mockMvc.perform(post("/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /** Posts the JSON, expects HTTP 400 with the given message, and checks nothing was stored. */
    private void payBad(String json, String expectedMessage) throws Exception {
        long before = paymentRepository.count();
        mockMvc.perform(post("/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(expectedMessage));
        assertEquals(before, paymentRepository.count(), "a rejected request must not store a payment");
    }

    private Payment storedPayment(String responseBody) {
        long id = ((Number) JsonPath.read(responseBody, "$.paymentId")).longValue();
        return paymentRepository.findById(id).orElseThrow();
    }

    // ---------- success ----------

    @Test
    void validCardSucceeds() throws Exception {
        String body = payOk("{\"bookingId\":101,\"amount\":8000.00,\"cardNumber\":\"4111111111111111\"}");

        assertEquals("SUCCESS", JsonPath.read(body, "$.status"));
        assertNotNull(JsonPath.read(body, "$.paymentId"));
        assertNull(JsonPath.read(body, "$.failureReason"));

        Payment stored = storedPayment(body);
        assertEquals(PaymentStatus.SUCCESS, stored.getStatus());
        assertEquals(101L, stored.getBookingId());
        assertEquals(0, new BigDecimal("8000.00").compareTo(stored.getAmount()));
        assertEquals("1111", stored.getCardLast4());
        assertNull(stored.getFailureReason());
    }

    @Test
    void spacesAndHyphensInTheCardNumberAreIgnored() throws Exception {
        String body = payOk("{\"bookingId\":102,\"amount\":500,\"cardNumber\":\"4111-1111 1111-1111\"}");

        assertEquals("SUCCESS", JsonPath.read(body, "$.status"));
        assertEquals("1111", storedPayment(body).getCardLast4());
    }

    // ---------- declines: normal business outcome, HTTP 200 ----------

    @Test
    void cardEndingIn0000IsDeclinedWithHttp200() throws Exception {
        // payOk() itself asserts HTTP 200. A decline must NOT be an HTTP error.
        String body = payOk("{\"bookingId\":201,\"amount\":8000.00,\"cardNumber\":\"4111111111110000\"}");

        assertEquals("FAILED", JsonPath.read(body, "$.status"));
        assertEquals("Card declined", JsonPath.read(body, "$.failureReason"));
        assertNotNull(JsonPath.read(body, "$.paymentId"));

        Payment stored = storedPayment(body);
        assertEquals(PaymentStatus.FAILED, stored.getStatus());
        assertEquals("Card declined", stored.getFailureReason());
        assertEquals("0000", stored.getCardLast4());
    }

    @Test
    void declineRuleAppliesAfterSpacesAreRemoved() throws Exception {
        String body = payOk("{\"bookingId\":202,\"amount\":100,\"cardNumber\":\"4111 1111 1111 0000\"}");

        assertEquals("FAILED", JsonPath.read(body, "$.status"));
        assertEquals("Card declined", JsonPath.read(body, "$.failureReason"));
    }

    @Test
    void nonNumericCardNumberIsDeclinedAsInvalid() throws Exception {
        String body = payOk("{\"bookingId\":203,\"amount\":100,\"cardNumber\":\"abcd-efgh-ijkl-mnop\"}");

        assertEquals("FAILED", JsonPath.read(body, "$.status"));
        assertEquals("Invalid card number", JsonPath.read(body, "$.failureReason"));
        assertNull(storedPayment(body).getCardLast4(), "garbage input must not be stored");
    }

    @Test
    void tooShortCardNumberIsDeclinedAsInvalid() throws Exception {
        String body = payOk("{\"bookingId\":204,\"amount\":100,\"cardNumber\":\"1234\"}");

        assertEquals("FAILED", JsonPath.read(body, "$.status"));
        assertEquals("Invalid card number", JsonPath.read(body, "$.failureReason"));
    }

    // ---------- card number is never stored ----------

    @Test
    void theFullCardNumberIsNeverStored() throws Exception {
        String cardNumber = "4242424242424242";
        String body = payOk("{\"bookingId\":301,\"amount\":250.50,\"cardNumber\":\"" + cardNumber + "\"}");

        assertEquals("4242", storedPayment(body).getCardLast4());

        // Look at the raw table too, so a column added later by mistake would be caught.
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("SELECT * FROM payment");
        assertFalse(rows.isEmpty());
        for (Map<String, Object> row : rows) {
            for (Object value : row.values()) {
                assertFalse(String.valueOf(value).contains(cardNumber),
                        "full card number found in the payment table");
            }
        }
    }

    @Test
    void requestToStringMasksTheCardNumber() {
        PaymentRequest request = new PaymentRequest(1L, new BigDecimal("10.00"), "4111111111111111");

        String text = request.toString();

        assertFalse(text.contains("4111111111111111"), "card number must not appear in toString()");
        assertTrue(text.contains("****"));
    }

    // ---------- amount handling ----------

    @Test
    void amountIsRoundedToTwoDecimals() throws Exception {
        String body = payOk("{\"bookingId\":401,\"amount\":100.456,\"cardNumber\":\"4111111111111111\"}");

        assertEquals(0, new BigDecimal("100.46").compareTo(storedPayment(body).getAmount()));
    }

    // ---------- bad requests: HTTP 400, nothing stored ----------

    @Test
    void missingBookingIdIs400() throws Exception {
        payBad("{\"amount\":100,\"cardNumber\":\"4111111111111111\"}", "bookingId is required");
    }

    @Test
    void missingAmountIs400() throws Exception {
        payBad("{\"bookingId\":1,\"cardNumber\":\"4111111111111111\"}", "amount is required");
    }

    @Test
    void zeroAmountIs400() throws Exception {
        payBad("{\"bookingId\":1,\"amount\":0,\"cardNumber\":\"4111111111111111\"}",
                "amount must be greater than zero");
    }

    @Test
    void negativeAmountIs400() throws Exception {
        payBad("{\"bookingId\":1,\"amount\":-5,\"cardNumber\":\"4111111111111111\"}",
                "amount must be greater than zero");
    }

    @Test
    void amountThatRoundsToZeroIs400() throws Exception {
        payBad("{\"bookingId\":1,\"amount\":0.004,\"cardNumber\":\"4111111111111111\"}",
                "amount must be greater than zero");
    }

    @Test
    void hugeAmountIs400() throws Exception {
        payBad("{\"bookingId\":1,\"amount\":100000000.00,\"cardNumber\":\"4111111111111111\"}",
                "amount is too large");
    }

    @Test
    void missingCardNumberIs400() throws Exception {
        payBad("{\"bookingId\":1,\"amount\":100}", "cardNumber is required");
    }

    @Test
    void blankCardNumberIs400() throws Exception {
        payBad("{\"bookingId\":1,\"amount\":100,\"cardNumber\":\"   \"}", "cardNumber is required");
    }

    @Test
    void malformedJsonIs400() throws Exception {
        long before = paymentRepository.count();

        mockMvc.perform(post("/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("this is not json"))
                .andExpect(status().isBadRequest());

        assertEquals(before, paymentRepository.count());
    }
}
