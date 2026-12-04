package com.tripsaga.booking;

import com.jayway.jsonpath.JsonPath;
import feign.FeignException;
import feign.Request;
import feign.Response;
import feign.RetryableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs the real booking-service (controller, orchestrator, JPA on in-memory H2) with the three
 * Feign clients replaced by Mockito mocks, so no other service or MySQL is needed.
 * Remote failures are simulated by throwing the same exceptions Feign throws for real.
 */
@SpringBootTest(properties = "tripsaga.compensation.retry-delay-ms=0")
@AutoConfigureMockMvc
@ActiveProfiles("h2")
@ExtendWith(OutputCaptureExtension.class)
class BookingSagaIntegrationTest {

    private static final long FLIGHT_ID = 1L;
    private static final long HOTEL_ID = 2L;
    private static final long FLIGHT_RES_ID = 11L;
    private static final long HOTEL_RES_ID = 22L;
    private static final long PAYMENT_ID = 33L;
    private static final String GOOD_CARD = "4111111111111111";
    private static final String DECLINED_CARD = "4111111111110000";

    @Autowired private MockMvc mockMvc;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private FailureRuleService failureRuleService;

    private String userToken;
    private String adminToken;

    @MockitoBean private FlightClient flightClient;
    @MockitoBean private HotelClient hotelClient;
    @MockitoBean private PaymentClient paymentClient;

    @BeforeEach
    void happyDefaults() throws Exception {
        failureRuleService.resetAll();
        userToken = TestAuth.login(mockMvc, TestAuth.USER, TestAuth.USER_PASSWORD);
        adminToken = TestAuth.login(mockMvc, TestAuth.ADMIN, TestAuth.ADMIN_PASSWORD);
        when(flightClient.getFlight(FLIGHT_ID)).thenReturn(new FlightDto(FLIGHT_ID, "AI-101", "Bengaluru", "Goa",
                new BigDecimal("4500.00"), 3));
        when(hotelClient.getHotel(HOTEL_ID)).thenReturn(new HotelDto(HOTEL_ID, "Sea View", "Goa",
                new BigDecimal("3000.00"), 2));
        when(flightClient.reserve(eq(FLIGHT_ID), any())).thenReturn(new ReservationResponse(FLIGHT_RES_ID, "RESERVED"));
        when(hotelClient.reserve(eq(HOTEL_ID), any())).thenReturn(new ReservationResponse(HOTEL_RES_ID, "RESERVED"));
        when(paymentClient.pay(any())).thenReturn(new PaymentResponse(PAYMENT_ID, "SUCCESS", null));
        when(flightClient.release(anyLong())).thenReturn(new ReservationResponse(FLIGHT_RES_ID, "RELEASED"));
        when(hotelClient.release(anyLong())).thenReturn(new ReservationResponse(HOTEL_RES_ID, "RELEASED"));
        when(paymentClient.refund(anyLong())).thenReturn(new RefundResponse(1L, PAYMENT_ID, "COMPLETED", new BigDecimal("7500.00")));
    }

    // ---------- helpers ----------

    private ResultActions postBooking(String card) throws Exception {
        String body = """
                {"flightId": %d, "hotelId": %d, "cardNumber": "%s"}
                """.formatted(FLIGHT_ID, HOTEL_ID, card);
        return mockMvc.perform(post("/bookings").header("Authorization", "Bearer " + userToken)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** Switches an admin failure rule on (or off) through the admin API. */
    private void rule(String type, Long targetId, boolean enabled) throws Exception {
        String target = targetId == null ? "" : ", \"targetId\": " + targetId;
        mockMvc.perform(put("/admin/failure-rules").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"" + type + "\"" + target + ", \"enabled\": " + enabled + "}"))
                .andExpect(status().isOk());
    }

    private void rule(String type, Long targetId) throws Exception {
        rule(type, targetId, true);
    }

    private Booking bookAndLoad(String card) throws Exception {
        String json = postBooking(card).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        assertFalse(json.contains(card), "full card number must never be returned");
        Number id = JsonPath.read(json, "$.id");
        return bookingRepository.findById(id.longValue()).orElseThrow();
    }

    private static Request request() {
        return Request.create(Request.HttpMethod.POST, "http://test", Map.of(), null, StandardCharsets.UTF_8, null);
    }

    /** The exception Feign throws for an HTTP error status, with a {status, message} body. */
    private static FeignException httpError(int status, String message) {
        Response response = Response.builder().status(status).reason("x").request(request()).headers(Map.of())
                .body("{\"status\":" + status + ",\"message\":\"" + message + "\"}", StandardCharsets.UTF_8)
                .build();
        return FeignException.errorStatus("test", response);
    }

    /** The exception Feign throws on a read timeout or refused connection. */
    private static RetryableException timeout() {
        return new RetryableException(-1, "Read timed out", Request.HttpMethod.POST,
                new SocketTimeoutException("Read timed out"), (Long) null, request());
    }

    /** The step log in compact form, e.g. "HOTEL EXECUTE FAILED BUSINESS". */
    private static List<String> stepLog(Booking b) {
        return b.getSteps().stream().map(StepLogEntry::toString).toList();
    }

    private void assertFailedAndCompensated(Booking b, FailureType type) {
        assertEquals(BookingStatus.FAILED, b.getStatus());
        assertEquals(type, b.getFailureType());
        assertEquals(Boolean.TRUE, b.getCompensationComplete());
        assertEquals(SagaStep.COMPENSATED, b.getSagaStep());
    }

    // ---------- scenarios ----------

    @Test
    void success_confirmsBooking_withServerSideTotal_andNoCompensation(CapturedOutput output) throws Exception {
        Booking b = bookAndLoad(GOOD_CARD);

        assertEquals(BookingStatus.CONFIRMED, b.getStatus());
        assertEquals(SagaStep.COMPLETED, b.getSagaStep());
        assertEquals(0, new BigDecimal("7500.00").compareTo(b.getTotalAmount()));
        assertEquals(FLIGHT_RES_ID, b.getFlightReservationId());
        assertEquals(HOTEL_RES_ID, b.getHotelReservationId());
        assertEquals(PAYMENT_ID, b.getPaymentId());
        assertEquals("1111", b.getCardLastFour());
        assertNull(b.getFailureReason());
        assertNull(b.getCompensationComplete());

        ArgumentCaptor<PaymentRequest> pay = ArgumentCaptor.forClass(PaymentRequest.class);
        InOrder order = inOrder(flightClient, hotelClient, paymentClient);
        order.verify(flightClient).reserve(eq(FLIGHT_ID), eq(new ReserveRequest(b.getId())));
        order.verify(hotelClient).reserve(eq(HOTEL_ID), eq(new ReserveRequest(b.getId())));
        order.verify(paymentClient).pay(pay.capture());
        assertEquals(0, new BigDecimal("7500.00").compareTo(pay.getValue().amount()));
        assertEquals(b.getId(), pay.getValue().bookingId());

        verify(paymentClient, never()).refund(anyLong());
        verify(hotelClient, never()).release(anyLong());
        verify(flightClient, never()).release(anyLong());
        assertFalse(output.getAll().contains(GOOD_CARD), "full card number must never be logged");
        assertEquals(List.of("FLIGHT EXECUTE SUCCESS", "HOTEL EXECUTE SUCCESS", "PAYMENT EXECUTE SUCCESS",
                "CONFIRM EXECUTE SUCCESS"), stepLog(b));
        assertEquals(TestAuth.USER, b.getOwnerUsername());
    }

    @Test
    void flightSoldOut_failsAsBusiness_nothingToUndo() throws Exception {
        when(flightClient.reserve(eq(FLIGHT_ID), any())).thenThrow(httpError(409, "No seats available on flight 1"));

        Booking b = bookAndLoad(GOOD_CARD);

        assertFailedAndCompensated(b, FailureType.BUSINESS);
        assertTrue(b.getFailureReason().contains("Flight reservation failed (business)"));
        assertTrue(b.getFailureReason().contains("No seats available"));
        assertNull(b.getFlightReservationId());
        verify(hotelClient, never()).reserve(anyLong(), any());
        verify(paymentClient, never()).pay(any());
        verify(flightClient, never()).release(anyLong());
        assertEquals(List.of("FLIGHT EXECUTE FAILED BUSINESS", "HOTEL EXECUTE SKIPPED", "PAYMENT EXECUTE SKIPPED",
                "CONFIRM EXECUTE SKIPPED", "FLIGHT COMPENSATE SKIPPED"), stepLog(b));
    }

    @Test
    void hotelSoldOut_releasesFlightOnly() throws Exception {
        when(hotelClient.reserve(eq(HOTEL_ID), any())).thenThrow(httpError(409, "No rooms available at hotel 2"));

        Booking b = bookAndLoad(GOOD_CARD);

        assertFailedAndCompensated(b, FailureType.BUSINESS);
        assertTrue(b.getFailureReason().contains("Hotel reservation failed (business)"));
        assertEquals(FLIGHT_RES_ID, b.getFlightReservationId());
        assertNull(b.getHotelReservationId());
        verify(paymentClient, never()).pay(any());
        verify(hotelClient, never()).release(anyLong());
        verify(flightClient).release(FLIGHT_RES_ID);
    }

    @Test
    void hotelSoldOut_isLoggedAsRealBusinessFailure() throws Exception {
        when(hotelClient.reserve(eq(HOTEL_ID), any())).thenThrow(httpError(409, "No rooms available at hotel 2"));

        Booking b = bookAndLoad(GOOD_CARD);

        assertEquals(List.of("FLIGHT EXECUTE SUCCESS", "HOTEL EXECUTE FAILED BUSINESS", "PAYMENT EXECUTE SKIPPED",
                "CONFIRM EXECUTE SKIPPED", "HOTEL COMPENSATE SKIPPED", "FLIGHT COMPENSATE SUCCESS"), stepLog(b));
        assertTrue(b.getSteps().get(1).getMessage().contains("No rooms available"));
    }

    @Test
    void paymentDeclined_http200WithFailedStatus_releasesHotelThenFlight_noRefund() throws Exception {
        when(paymentClient.pay(any())).thenReturn(new PaymentResponse(PAYMENT_ID, "FAILED", "Card declined"));

        Booking b = bookAndLoad(DECLINED_CARD);

        assertFailedAndCompensated(b, FailureType.BUSINESS);
        assertEquals("Payment declined: Card declined", b.getFailureReason());
        assertEquals("FAILED", b.getPaymentStatus());
        InOrder order = inOrder(hotelClient, flightClient);
        order.verify(hotelClient).release(HOTEL_RES_ID);
        order.verify(flightClient).release(FLIGHT_RES_ID);
        verify(paymentClient, never()).refund(anyLong());
        assertEquals(List.of("FLIGHT EXECUTE SUCCESS", "HOTEL EXECUTE SUCCESS", "PAYMENT EXECUTE FAILED BUSINESS",
                "CONFIRM EXECUTE SKIPPED", "PAYMENT COMPENSATE SKIPPED", "HOTEL COMPENSATE SUCCESS",
                "FLIGHT COMPENSATE SUCCESS"), stepLog(b));
    }

    @Test
    void failureAfterPayment_refundsThenReleasesHotelThenFlight() throws Exception {
        rule("AFTER_PAYMENT", null);
        Booking b = bookAndLoad(GOOD_CARD);

        assertFailedAndCompensated(b, FailureType.SIMULATED);
        assertTrue(b.getFailureReason().contains("Simulated failure after payment (admin rule: fail after payment)"));
        assertEquals(PAYMENT_ID, b.getPaymentId());
        InOrder order = inOrder(paymentClient, hotelClient, flightClient);
        order.verify(paymentClient).refund(PAYMENT_ID);
        order.verify(hotelClient).release(HOTEL_RES_ID);
        order.verify(flightClient).release(FLIGHT_RES_ID);
        assertEquals("refund payment 33: OK; release hotel reservation 22: OK; release flight reservation 11: OK",
                b.getCompensationLog());
        assertEquals(List.of("FLIGHT EXECUTE SUCCESS", "HOTEL EXECUTE SUCCESS", "PAYMENT EXECUTE SUCCESS",
                "CONFIRM EXECUTE FAILED SIMULATED", "PAYMENT COMPENSATE SUCCESS", "HOTEL COMPENSATE SUCCESS",
                "FLIGHT COMPENSATE SUCCESS"), stepLog(b));
    }

    @Test
    void paymentTimeout_isTechnical_notRetried_releasesReservations() throws Exception {
        when(paymentClient.pay(any())).thenThrow(timeout());

        Booking b = bookAndLoad(GOOD_CARD);

        assertFailedAndCompensated(b, FailureType.TECHNICAL);
        assertTrue(b.getFailureReason().contains("Payment failed (technical): no response"));
        assertNull(b.getPaymentId());
        verify(paymentClient, times(1)).pay(any()); // pay is never retried
        assertTrue(stepLog(b).contains("PAYMENT EXECUTE FAILED TECHNICAL"));
        verify(paymentClient, never()).refund(anyLong());
        InOrder order = inOrder(hotelClient, flightClient);
        order.verify(hotelClient).release(HOTEL_RES_ID);
        order.verify(flightClient).release(FLIGHT_RES_ID);
    }

    @Test
    void hotelServerError_isTechnical_notRetried_releasesFlight() throws Exception {
        when(hotelClient.reserve(eq(HOTEL_ID), any())).thenThrow(httpError(500, "boom"));

        Booking b = bookAndLoad(GOOD_CARD);

        assertFailedAndCompensated(b, FailureType.TECHNICAL);
        assertTrue(b.getFailureReason().contains("Hotel reservation failed (technical): HTTP 500"));
        verify(hotelClient, times(1)).reserve(anyLong(), any());
        verify(flightClient).release(FLIGHT_RES_ID);
    }

    @Test
    void compensationFailure_isRetried3Times_andDoesNotStopTheRest(CapturedOutput output) throws Exception {
        when(hotelClient.release(HOTEL_RES_ID)).thenThrow(httpError(503, "down"));

        rule("AFTER_PAYMENT", null);
        Booking b = bookAndLoad(GOOD_CARD);

        assertEquals(BookingStatus.FAILED, b.getStatus());
        assertEquals(Boolean.FALSE, b.getCompensationComplete());
        assertEquals(SagaStep.COMPENSATION_FAILED, b.getSagaStep());
        verify(hotelClient, times(3)).release(HOTEL_RES_ID);
        InOrder order = inOrder(paymentClient, hotelClient, flightClient);
        order.verify(paymentClient).refund(PAYMENT_ID);
        order.verify(hotelClient, times(3)).release(HOTEL_RES_ID);
        order.verify(flightClient).release(FLIGHT_RES_ID); // still attempted
        assertTrue(b.getCompensationLog().contains("release hotel reservation 22: FAILED (HTTP 503 - down)"));
        assertTrue(b.getCompensationLog().contains("release flight reservation 11: OK"));
        assertTrue(stepLog(b).contains("HOTEL COMPENSATE FAILED"));
        assertTrue(stepLog(b).contains("FLIGHT COMPENSATE SUCCESS"));
        assertTrue(output.getAll().contains("COMPENSATION INCOMPLETE"));
        assertTrue(output.getAll().contains("hotelReservationId=22"));
    }

    @Test
    void compensationRetry_succeedsOnSecondAttempt() throws Exception {
        when(flightClient.release(FLIGHT_RES_ID)).thenThrow(timeout())
                .thenReturn(new ReservationResponse(FLIGHT_RES_ID, "RELEASED"));
        when(hotelClient.reserve(eq(HOTEL_ID), any())).thenThrow(httpError(409, "sold out"));

        Booking b = bookAndLoad(GOOD_CARD);

        assertFailedAndCompensated(b, FailureType.BUSINESS);
        verify(flightClient, times(2)).release(FLIGHT_RES_ID);
    }

    @Test
    void compensation4xx_isNotRetried() throws Exception {
        when(flightClient.release(FLIGHT_RES_ID)).thenThrow(httpError(404, "Reservation 11 not found"));
        when(hotelClient.reserve(eq(HOTEL_ID), any())).thenThrow(httpError(409, "sold out"));

        Booking b = bookAndLoad(GOOD_CARD);

        assertEquals(Boolean.FALSE, b.getCompensationComplete());
        verify(flightClient, times(1)).release(FLIGHT_RES_ID);
    }

    // ---------- admin failure rules ----------

    @Test
    void simulatedFlightFailure_doesNotCallFlightService_nothingToUndo() throws Exception {
        rule("FLIGHT", FLIGHT_ID);
        Booking b = bookAndLoad(GOOD_CARD);

        assertFailedAndCompensated(b, FailureType.SIMULATED);
        assertTrue(b.getFailureReason().contains("flight-service was not called"));
        assertTrue(b.getFailureReason().contains("admin rule: fail flight 1"));
        verify(flightClient, never()).reserve(anyLong(), any());
        verify(flightClient, never()).release(anyLong());
        verify(hotelClient, never()).reserve(anyLong(), any());
        verifyNoInteractions(paymentClient);
        assertEquals(List.of("FLIGHT EXECUTE FAILED SIMULATED", "HOTEL EXECUTE SKIPPED", "PAYMENT EXECUTE SKIPPED",
                "CONFIRM EXECUTE SKIPPED", "FLIGHT COMPENSATE SKIPPED"), stepLog(b));
    }

    @Test
    void simulatedHotelFailure_doesNotCallHotelService_releasesFlight() throws Exception {
        rule("HOTEL", HOTEL_ID);
        Booking b = bookAndLoad(GOOD_CARD);

        assertFailedAndCompensated(b, FailureType.SIMULATED);
        verify(hotelClient, never()).reserve(anyLong(), any());
        verify(hotelClient, never()).release(anyLong());
        verifyNoInteractions(paymentClient);
        verify(flightClient).release(FLIGHT_RES_ID);
        assertEquals(List.of("FLIGHT EXECUTE SUCCESS", "HOTEL EXECUTE FAILED SIMULATED", "PAYMENT EXECUTE SKIPPED",
                "CONFIRM EXECUTE SKIPPED", "HOTEL COMPENSATE SKIPPED", "FLIGHT COMPENSATE SUCCESS"), stepLog(b));
    }

    @Test
    void simulatedPaymentFailure_doesNotCallPaymentService_releasesHotelThenFlight() throws Exception {
        rule("PAYMENT_DECLINE", null);
        Booking b = bookAndLoad(GOOD_CARD);

        assertFailedAndCompensated(b, FailureType.SIMULATED);
        assertNull(b.getPaymentId());
        verifyNoInteractions(paymentClient);
        InOrder order = inOrder(hotelClient, flightClient);
        order.verify(hotelClient).release(HOTEL_RES_ID);
        order.verify(flightClient).release(FLIGHT_RES_ID);
        assertEquals(List.of("FLIGHT EXECUTE SUCCESS", "HOTEL EXECUTE SUCCESS", "PAYMENT EXECUTE FAILED SIMULATED",
                "CONFIRM EXECUTE SKIPPED", "PAYMENT COMPENSATE SKIPPED", "HOTEL COMPENSATE SUCCESS",
                "FLIGHT COMPENSATE SUCCESS"), stepLog(b));
    }

    @Test
    void noRules_confirms_andStepLogIsReturnedInOrder() throws Exception {
        postBooking(GOOD_CARD).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.ownerUsername").value(TestAuth.USER))
                .andExpect(jsonPath("$.simulateFailureAt").doesNotExist())
                .andExpect(jsonPath("$.steps.length()").value(4))
                .andExpect(jsonPath("$.steps[0].step").value("FLIGHT"))
                .andExpect(jsonPath("$.steps[0].action").value("EXECUTE"))
                .andExpect(jsonPath("$.steps[0].outcome").value("SUCCESS"))
                .andExpect(jsonPath("$.steps[0].message").value("Seat reserved (reservation 11)"))
                .andExpect(jsonPath("$.steps[0].timestamp").exists())
                .andExpect(jsonPath("$.steps[3].step").value("CONFIRM"));
    }

    @Test
    void simulatedFailure_isHiddenFromUser_butVisibleToAdmin() throws Exception {
        rule("HOTEL", HOTEL_ID);
        String json = postBooking(GOOD_CARD).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureType").doesNotExist())
                .andExpect(jsonPath("$.failureReason").value("Hotel reservation failed: the room could not be reserved"))
                .andExpect(jsonPath("$.steps[1].outcome").value("FAILED"))
                .andExpect(jsonPath("$.steps[1].failureType").doesNotExist())
                .andExpect(jsonPath("$.steps[1].message").value("Hotel reservation failed: the room could not be reserved"))
                .andReturn().getResponse().getContentAsString();
        assertFalse(json.toLowerCase().contains("simulat"), "user view must not reveal a simulated failure");
        assertFalse(json.toLowerCase().contains("admin rule"));
        Number id = JsonPath.read(json, "$.id");

        mockMvc.perform(get("/admin/bookings/" + id).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.failureType").value("SIMULATED"))
                .andExpect(jsonPath("$.steps[1].failureType").value("SIMULATED"))
                .andExpect(jsonPath("$.steps[1].message").value(
                        "Simulated failure at hotel reservation, hotel-service was not called (admin rule: fail hotel 2)"))
                .andExpect(jsonPath("$.steps[5].action").value("COMPENSATE"))
                .andExpect(jsonPath("$.steps[5].failureType").doesNotExist());
    }

    @Test
    void realFailure_keepsItsReasonForUser_butNoFailureType() throws Exception {
        when(hotelClient.reserve(eq(HOTEL_ID), any())).thenThrow(httpError(409, "No rooms available at hotel 2"));
        postBooking(GOOD_CARD).andExpect(status().isCreated())
                .andExpect(jsonPath("$.failureType").doesNotExist())
                .andExpect(jsonPath("$.failureReason").value(
                        org.hamcrest.Matchers.containsString("No rooms available at hotel 2")));
    }

    @Test
    void flightRule_onlyAffectsThatFlight() throws Exception {
        rule("FLIGHT", 99L);
        rule("HOTEL", 98L);
        Booking b = bookAndLoad(GOOD_CARD);
        assertEquals(BookingStatus.CONFIRMED, b.getStatus());
    }

    @Test
    void switchedOffRule_hasNoEffect() throws Exception {
        rule("PAYMENT_DECLINE", null);
        rule("PAYMENT_DECLINE", null, false);
        Booking b = bookAndLoad(GOOD_CARD);
        assertEquals(BookingStatus.CONFIRMED, b.getStatus());
    }

    @Test
    void severalRules_firstMatchingSagaStepFails() throws Exception {
        rule("AFTER_PAYMENT", null);
        rule("PAYMENT_DECLINE", null);
        rule("HOTEL", HOTEL_ID);

        Booking b = bookAndLoad(GOOD_CARD);

        assertFailedAndCompensated(b, FailureType.SIMULATED);
        verify(hotelClient, never()).reserve(anyLong(), any());
        verifyNoInteractions(paymentClient);
        assertEquals(List.of("FLIGHT EXECUTE SUCCESS", "HOTEL EXECUTE FAILED SIMULATED", "PAYMENT EXECUTE SKIPPED",
                "CONFIRM EXECUTE SKIPPED", "HOTEL COMPENSATE SKIPPED", "FLIGHT COMPENSATE SUCCESS"), stepLog(b));
    }

    @Test
    void paymentDeclineRule_andAfterPayment_paymentDeclineWins() throws Exception {
        rule("AFTER_PAYMENT", null);
        rule("PAYMENT_DECLINE", null);
        Booking b = bookAndLoad(GOOD_CARD);
        assertTrue(stepLog(b).contains("PAYMENT EXECUTE FAILED SIMULATED"));
        verifyNoInteractions(paymentClient);
    }

    @Test
    void resetAll_removesEveryRule() throws Exception {
        rule("FLIGHT", FLIGHT_ID);
        rule("AFTER_PAYMENT", null);
        mockMvc.perform(delete("/admin/failure-rules").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/admin/failure-rules").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        assertEquals(BookingStatus.CONFIRMED, bookAndLoad(GOOD_CARD).getStatus());
    }

    @Test
    void invalidRules_return400() throws Exception {
        String[] bodies = {
                "{\"type\":\"FLIGHT\",\"enabled\":true}",
                "{\"type\":\"PAYMENT_DECLINE\",\"targetId\":1,\"enabled\":true}",
                "{\"type\":\"SOMEWHERE\",\"enabled\":true}",
                "{\"type\":\"HOTEL\",\"targetId\":2}",
                "{\"enabled\":true}"
        };
        for (String body : bodies) {
            mockMvc.perform(put("/admin/failure-rules").header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void simulateFailureAt_isRejected_andCreatesNothing() throws Exception {
        long before = bookingRepository.count();
        mockMvc.perform(post("/bookings").header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"flightId\":1,\"hotelId\":2,\"cardNumber\":\"4111111111111111\",\"simulateFailureAt\":\"HOTEL\"}"))
                .andExpect(status().isBadRequest());
        assertEquals(before, bookingRepository.count());
    }

    // ---------- payment reference ----------

    @Test
    void paymentReference_isStored_shownInTheStepLog_andUsedForTheRefund() throws Exception {
        when(paymentClient.pay(any())).thenReturn(new PaymentResponse(PAYMENT_ID, "PAY-TEST2345", "SUCCESS", null, false));
        rule("AFTER_PAYMENT", null);

        Booking b = bookAndLoad(GOOD_CARD);

        assertEquals("PAY-TEST2345", b.getPaymentReference());
        assertTrue(b.getSteps().stream().anyMatch(s -> s.getMessage() != null
                && s.getMessage().equals("Charged " + b.getTotalAmount() + " (PAY-TEST2345)")));
        assertTrue(b.getCompensationLog().startsWith("refund PAY-TEST2345: OK"), b.getCompensationLog());
        ArgumentCaptor<PaymentRequest> pay = ArgumentCaptor.forClass(PaymentRequest.class);
        verify(paymentClient).pay(pay.capture());
        assertEquals(TestAuth.USER, pay.getValue().username());
        mockMvc.perform(get("/bookings/" + b.getId()).header("Authorization", "Bearer " + userToken))
                .andExpect(jsonPath("$.paymentReference").value("PAY-TEST2345"));
    }

    // ---------- demo wallet ----------

    @Autowired private AppUserRepository appUsers;

    private ResultActions postWalletBooking(String extra) throws Exception {
        return mockMvc.perform(post("/bookings").header("Authorization", "Bearer " + userToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"flightId\":1,\"hotelId\":2,\"paymentMethod\":\"WALLET\"" + extra + "}"));
    }

    private Booking walletBookAndLoad() throws Exception {
        String json = postWalletBooking("").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return bookingRepository.findById(((Number) JsonPath.read(json, "$.id")).longValue()).orElseThrow();
    }

    @Test
    void walletBooking_paysFromTheCallersWallet_withNoCard() throws Exception {
        Booking b = walletBookAndLoad();

        assertEquals(BookingStatus.CONFIRMED, b.getStatus());
        assertEquals(PaymentMethod.WALLET, b.getPaymentMethod());
        assertNull(b.getCardLastFour());
        ArgumentCaptor<PaymentRequest> pay = ArgumentCaptor.forClass(PaymentRequest.class);
        verify(paymentClient).pay(pay.capture());
        assertEquals(PaymentMethod.WALLET, pay.getValue().method());
        assertNull(pay.getValue().cardNumber());
        assertEquals(appUsers.findByUsername(TestAuth.USER).orElseThrow().getId(), pay.getValue().userId());
        assertTrue(b.getSteps().get(2).getMessage().contains("from wallet"));
    }

    @Test
    void cardBooking_sendsMethodCard() throws Exception {
        bookAndLoad(GOOD_CARD);
        ArgumentCaptor<PaymentRequest> pay = ArgumentCaptor.forClass(PaymentRequest.class);
        verify(paymentClient).pay(pay.capture());
        assertEquals(PaymentMethod.CARD, pay.getValue().method());
    }

    @Test
    void insufficientBalance_isBusinessFailure_releasesHotelThenFlight_noRefund() throws Exception {
        when(paymentClient.pay(any())).thenReturn(new PaymentResponse(PAYMENT_ID, "FAILED", "Insufficient balance"));

        Booking b = walletBookAndLoad();

        assertFailedAndCompensated(b, FailureType.BUSINESS);
        assertEquals("Payment declined: Insufficient balance", b.getFailureReason());
        InOrder order = inOrder(hotelClient, flightClient);
        order.verify(hotelClient).release(HOTEL_RES_ID);
        order.verify(flightClient).release(FLIGHT_RES_ID);
        verify(paymentClient, never()).refund(anyLong());
    }

    @Test
    void walletBooking_failingAfterPayment_isRefunded() throws Exception {
        rule("AFTER_PAYMENT", null);
        Booking b = walletBookAndLoad();
        assertFailedAndCompensated(b, FailureType.SIMULATED);
        verify(paymentClient).refund(PAYMENT_ID);
    }

    @Test
    void walletBooking_withACard_is400_andCreatesNothing() throws Exception {
        long before = bookingRepository.count();
        postWalletBooking(",\"cardNumber\":\"4111111111111111\"").andExpect(status().isBadRequest());
        mockMvc.perform(post("/bookings").header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"flightId\":1,\"hotelId\":2,\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isBadRequest());
        assertEquals(before, bookingRepository.count());
        verify(paymentClient, never()).pay(any());
    }

    @Test
    void wallet_showsOnlyTheCallersOwnBalance() throws Exception {
        long userId = appUsers.findByUsername(TestAuth.USER).orElseThrow().getId();
        when(paymentClient.getWallet(userId)).thenReturn(new WalletDto(userId, new BigDecimal("12500.00"), List.of(
                new WalletDto.Entry("DEBIT", new BigDecimal("7500.00"), PAYMENT_ID, null))));

        mockMvc.perform(get("/wallet").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(12500.0))
                .andExpect(jsonPath("$.entries[0].type").value("DEBIT"))
                .andExpect(jsonPath("$.userId").doesNotExist());
        verify(paymentClient).getWallet(userId);
        mockMvc.perform(get("/wallet")).andExpect(status().isUnauthorized());
    }

    @Test
    void wallet_paymentServiceDown_is503() throws Exception {
        when(paymentClient.getWallet(anyLong())).thenThrow(timeout());
        mockMvc.perform(get("/wallet").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void walletReset_isAdminOnly() throws Exception {
        long userId = appUsers.findByUsername(TestAuth.USER).orElseThrow().getId();
        when(paymentClient.resetWallet(userId)).thenReturn(new WalletDto(userId, new BigDecimal("20000.00"), List.of()));

        mockMvc.perform(post("/admin/wallets/" + TestAuth.USER + "/reset").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        verify(paymentClient, never()).resetWallet(anyLong());
        mockMvc.perform(post("/admin/wallets/" + TestAuth.USER + "/reset").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(20000.0));
        mockMvc.perform(post("/admin/wallets/nobody/reset").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    // ---------- rejected before a booking exists ----------

    @Test
    void invalidRequests_return400_andCreateNothing() throws Exception {
        long before = bookingRepository.count();
        String[] bodies = {
                "{\"hotelId\":2,\"cardNumber\":\"4111111111111111\"}",
                "{\"flightId\":1,\"cardNumber\":\"4111111111111111\"}",
                "{\"flightId\":1,\"hotelId\":2}",
                "{\"flightId\":1,\"hotelId\":2,\"cardNumber\":\"12ab\"}",
                "{\"flightId\":-1,\"hotelId\":2,\"cardNumber\":\"4111111111111111\"}",
                "{\"flightId\":\"abc\",\"hotelId\":2,\"cardNumber\":\"4111111111111111\"}",
                "not json"
        };
        for (String body : bodies) {
            mockMvc.perform(post("/bookings").header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400));
        }
        assertEquals(before, bookingRepository.count());
        verify(flightClient, never()).reserve(anyLong(), any());
    }

    @Test
    void unknownFlight_returns404_andCreatesNothing() throws Exception {
        long before = bookingRepository.count();
        when(flightClient.getFlight(FLIGHT_ID)).thenThrow(httpError(404, "Flight 1 not found"));

        postBooking(GOOD_CARD).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Flight 1 not found"));
        assertEquals(before, bookingRepository.count());
        verify(flightClient, never()).reserve(anyLong(), any());
    }

    @Test
    void unknownHotel_returns404_andCreatesNothing() throws Exception {
        long before = bookingRepository.count();
        when(hotelClient.getHotel(HOTEL_ID)).thenThrow(httpError(404, "Hotel 2 not found"));

        postBooking(GOOD_CARD).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Hotel 2 not found"));
        assertEquals(before, bookingRepository.count());
    }

    @Test
    void lookupServiceDown_returns503_andCreatesNothing() throws Exception {
        long before = bookingRepository.count();
        when(hotelClient.getHotel(HOTEL_ID)).thenThrow(timeout());

        postBooking(GOOD_CARD).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("hotel-service is unavailable"));
        assertEquals(before, bookingRepository.count());
        verify(flightClient, never()).reserve(anyLong(), any());
    }

    // ---------- reads ----------

    @Test
    void getBookings_listsAndFindsById_and404ForUnknown() throws Exception {
        Booking b = bookAndLoad(GOOD_CARD);

        mockMvc.perform(get("/bookings/" + b.getId()).header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.cardLastFour").value("1111"));
        mockMvc.perform(get("/bookings").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(b.getId()));
        mockMvc.perform(get("/bookings/999999").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
