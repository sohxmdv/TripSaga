package com.tripsaga.payment;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /me/** and /admin/payments: ownership from the token, receipts, ledger, filters and totals. */
@SpringBootTest(properties = "tripsaga.wallet.start-balance=1000")
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class PaymentReadApiTest {

    private static final AtomicLong IDS = new AtomicLong(800_000);

    @Autowired private MockMvc mockMvc;
    @Autowired private PaymentService paymentService;
    @Autowired private RefundService refundService;
    @Autowired private WalletService walletService;

    private static long next() { return IDS.incrementAndGet(); }

    private Payment pay(long user, String name, String amount, PaymentMethod m, String cardNo) {
        return paymentService.process(new PaymentRequest(next(), new BigDecimal(amount), cardNo, m, user, name));
    }

    @Test
    void me_needsAValidToken() throws Exception {
        mockMvc.perform(get("/me/payments")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/me/wallet")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/me/payments").header("Authorization", "Bearer "
                + TestJwt.sign(TestJwt.SECRET, 5, "x", "USER", Instant.now().minusSeconds(5)))).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/me/payments").header("Authorization", "Bearer "
                + TestJwt.sign("some-other-secret-0123456789-abcdefgh", 5, "x", "USER", Instant.now().plusSeconds(60))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void usersSeeOnlyTheirOwnTransactions_ownershipFromTheToken() throws Exception {
        long me = next(), other = next();
        Payment mine = pay(me, "meera", "300", PaymentMethod.CARD, "4111111111111111");
        Payment theirs = pay(other, "omar", "400", PaymentMethod.CARD, "4111111111111111");
        String token = TestJwt.user(me, "meera");

        String json = mockMvc.perform(get("/me/payments").param("userId", String.valueOf(other))
                        .header("Authorization", "Bearer " + token).header("X-User-Id", String.valueOf(other)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Integer> ids = JsonPath.read(json, "$[*].id");
        assertTrue(ids.contains(mine.getId().intValue()));
        assertFalse(ids.contains(theirs.getId().intValue()));

        mockMvc.perform(get("/me/payments/" + theirs.getId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/me/payments/" + mine.getId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaction.reference").value(mine.getReference()))
                .andExpect(jsonPath("$.transaction.cardLast4").value("1111"))
                .andExpect(jsonPath("$.history[0].type").value("CHARGED"))
                .andExpect(jsonPath("$.refund").doesNotExist());
    }

    @Test
    void receipt_showsTheRefundTrail() throws Exception {
        long me = next();
        Payment p = pay(me, "meera", "500", PaymentMethod.WALLET, null);
        refundService.refund(p.getId());
        mockMvc.perform(get("/me/payments/" + p.getId()).header("Authorization", "Bearer " + TestJwt.user(me, "meera")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaction.status").value("REFUNDED"))
                .andExpect(jsonPath("$.history[0].type").value("CHARGED"))
                .andExpect(jsonPath("$.history[1].type").value("REFUNDED"))
                .andExpect(jsonPath("$.history[1].detail").value("Returned to the demo wallet"))
                .andExpect(jsonPath("$.refund.amount").value(500.0));
    }

    @Test
    void walletLedger_showsMovementsWithBalanceAfterAndReferences() throws Exception {
        long me = next();
        Payment p = pay(me, "meera", "250", PaymentMethod.WALLET, null);
        refundService.refund(p.getId());
        pay(me, "meera", "100", PaymentMethod.WALLET, null);
        walletService.reset(me);
        mockMvc.perform(get("/me/wallet").header("Authorization", "Bearer " + TestJwt.user(me, "meera")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(1000.0))
                .andExpect(jsonPath("$.lastResetAt").exists())
                .andExpect(jsonPath("$.entries.length()").value(3))
                .andExpect(jsonPath("$.entries[0].type").value("DEBIT"))
                .andExpect(jsonPath("$.entries[0].balanceAfter").value(900.0))
                .andExpect(jsonPath("$.entries[1].type").value("REFUND_CREDIT"))
                .andExpect(jsonPath("$.entries[1].balanceAfter").value(1000.0))
                .andExpect(jsonPath("$.entries[2].balanceAfter").value(750.0))
                .andExpect(jsonPath("$.entries[2].reference").value(p.getReference()));
    }

    @Test
    void admin_needsAdmin_andFiltersWithTotals() throws Exception {
        mockMvc.perform(get("/admin/payments").header("Authorization", "Bearer " + TestJwt.user(next(), "x")))
                .andExpect(status().isForbidden());
        String who = "auditor" + next();
        long u = next();
        Payment a = pay(u, who, "1000", PaymentMethod.CARD, "4111111111111111");
        pay(u, who, "250", PaymentMethod.CARD, "4111111111111111");
        Payment c = pay(u, who, "300", PaymentMethod.WALLET, null);
        pay(u, who, "75", PaymentMethod.CARD, "4111111111110000"); // declined
        refundService.refund(a.getId());
        refundService.refund(c.getId());
        String admin = "Bearer " + TestJwt.admin();

        mockMvc.perform(get("/admin/payments").param("user", who.toUpperCase()).header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.charged").value(1550.0))
                .andExpect(jsonPath("$.totals.refunded").value(1300.0))
                .andExpect(jsonPath("$.totals.net").value(250.0))
                .andExpect(jsonPath("$.totals.count").value(4))
                .andExpect(jsonPath("$.totals.declined").value(1))
                .andExpect(jsonPath("$.payments.length()").value(4));
        mockMvc.perform(get("/admin/payments").param("user", who).param("status", "REFUNDED").param("method", "WALLET")
                        .header("Authorization", admin))
                .andExpect(jsonPath("$.payments.length()").value(1))
                .andExpect(jsonPath("$.payments[0].reference").value(c.getReference()));
        mockMvc.perform(get("/admin/payments").param("bookingId", String.valueOf(a.getBookingId())).header("Authorization", admin))
                .andExpect(jsonPath("$.payments.length()").value(1));
        String today = LocalDate.now().toString();
        mockMvc.perform(get("/admin/payments").param("user", who).param("from", today).param("to", today)
                        .header("Authorization", admin)).andExpect(jsonPath("$.totals.count").value(4));
        mockMvc.perform(get("/admin/payments").param("user", who).param("from", LocalDate.now().plusDays(1).toString())
                        .header("Authorization", admin)).andExpect(jsonPath("$.totals.count").value(0));
        mockMvc.perform(get("/admin/payments").param("status", "LOST").header("Authorization", admin))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/admin/payments/" + a.getId()).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.history.length()").value(2));
    }
}
