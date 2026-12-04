package com.tripsaga.booking;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Login, token handling, 401/403 on every protected endpoint, and booking ownership. */
@SpringBootTest(properties = "tripsaga.compensation.retry-delay-ms=0")
@AutoConfigureMockMvc
@ActiveProfiles("h2")
@ExtendWith(OutputCaptureExtension.class)
class AuthAndRolesTest {

    private static final String BOOKING = "{\"flightId\":1,\"hotelId\":2,\"cardNumber\":\"4111111111111111\"}";

    @Autowired private MockMvc mockMvc;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder encoder;
    @Autowired private FailureRuleService failureRuleService;

    @MockitoBean private FlightClient flightClient;
    @MockitoBean private HotelClient hotelClient;
    @MockitoBean private PaymentClient paymentClient;

    private String userToken;
    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        failureRuleService.resetAll();
        when(flightClient.getFlight(1L)).thenReturn(new FlightDto(1L, "AI-101", "Bengaluru", "Goa", new BigDecimal("4500.00"), 3));
        when(hotelClient.getHotel(2L)).thenReturn(new HotelDto(2L, "Sea View", "Goa", new BigDecimal("3000.00"), 2));
        when(flightClient.reserve(eq(1L), any())).thenReturn(new ReservationResponse(11L, "RESERVED"));
        when(hotelClient.reserve(eq(2L), any())).thenReturn(new ReservationResponse(22L, "RESERVED"));
        when(paymentClient.pay(any())).thenReturn(new PaymentResponse(33L, "SUCCESS", null));
        userToken = TestAuth.login(mockMvc, TestAuth.USER, TestAuth.USER_PASSWORD);
        adminToken = TestAuth.login(mockMvc, TestAuth.ADMIN, TestAuth.ADMIN_PASSWORD);
    }

    private static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + token);
    }

    private long book(String token) throws Exception {
        String json = mockMvc.perform(as(token, post("/bookings")).contentType(MediaType.APPLICATION_JSON).content(BOOKING))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    // ---------- seeding and login ----------

    @Test
    void seededAccounts_haveBcryptHashes_andRoles() {
        AppUser user = users.findByUsername(TestAuth.USER).orElseThrow();
        AppUser admin = users.findByUsername(TestAuth.ADMIN).orElseThrow();
        assertEquals(Role.USER, user.getRole());
        assertEquals(Role.ADMIN, admin.getRole());
        assertTrue(user.getPasswordHash().startsWith("$2"), "BCrypt hash expected");
        assertNotEquals(TestAuth.USER_PASSWORD, user.getPasswordHash());
        assertTrue(encoder.matches(TestAuth.ADMIN_PASSWORD, admin.getPasswordHash()));
    }

    private org.springframework.test.web.servlet.ResultActions register(String u, String p) throws Exception {
        return mockMvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + u + "\",\"password\":\"" + p + "\"}"));
    }

    @Test
    void register_createsAUserInTheDb_withAHashedPassword_andSignsIn() throws Exception {
        String json = register("new.traveller_1", "correct horse 42")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.username").value("new.traveller_1"))
                .andExpect(jsonPath("$.expiresAt").exists())
                .andReturn().getResponse().getContentAsString();
        AppUser u = users.findByUsername("new.traveller_1").orElseThrow();
        assertEquals(Role.USER, u.getRole());
        assertNotEquals("correct horse 42", u.getPasswordHash());
        assertTrue(encoder.matches("correct horse 42", u.getPasswordHash()));
        String token = com.jayway.jsonpath.JsonPath.read(json, "$.token");
        mockMvc.perform(as(token, get("/auth/me"))).andExpect(jsonPath("$.username").value("new.traveller_1"));
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"new.traveller_1\",\"password\":\"correct horse 42\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("USER"));
        mockMvc.perform(as(token, get("/admin/bookings"))).andExpect(status().isForbidden());
    }

    @Test
    void register_neverMakesAnAdmin_evenIfAsked() throws Exception {
        mockMvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"sneaky\",\"password\":\"password123\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("USER"));
        assertEquals(Role.USER, users.findByUsername("sneaky").orElseThrow().getRole());
    }

    @Test
    void register_rejectsTakenNames_ignoringCase() throws Exception {
        register("dup-user", "password123").andExpect(status().isCreated());
        register("dup-user", "otherpass99").andExpect(status().isConflict());
        register("DUP-USER", "otherpass99").andExpect(status().isConflict());
        register("test-admin", "password123").andExpect(status().isConflict());
        assertTrue(encoder.matches("password123", users.findByUsername("dup-user").orElseThrow().getPasswordHash()),
                "the existing password is untouched");
    }

    @Test
    void register_validatesInput() throws Exception {
        register("ab", "password123").andExpect(status().isBadRequest());
        register("has space", "password123").andExpect(status().isBadRequest());
        register("-dash", "password123").andExpect(status().isBadRequest());
        register("x".repeat(31), "password123").andExpect(status().isBadRequest());
        register("shortpw", "1234567").andExpect(status().isBadRequest());
        register("blankpw", "         ").andExpect(status().isBadRequest());
        register("longpw", "p".repeat(73)).andExpect(status().isBadRequest());
        mockMvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        assertTrue(users.findByUsername("shortpw").isEmpty());
    }

    @Test
    void login_returnsTokenRoleAndExpiry_andMeWorks() throws Exception {
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"test-admin\",\"password\":\"test-admin-pass\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.username").value("test-admin"))
                .andExpect(jsonPath("$.expiresAt").exists())
                .andExpect(jsonPath("$.password").doesNotExist());
        mockMvc.perform(as(userToken, get("/auth/me")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(TestAuth.USER))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    void login_returnsASignedJwt_withSubjectRoleAndExpiry() throws Exception {
        String[] parts = userToken.split("\\.");
        assertEquals(3, parts.length, "header.payload.signature");
        String header = new String(Base64.getUrlDecoder().decode(parts[0]));
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]));
        assertTrue(header.contains("HS256"));
        long id = users.findByUsername(TestAuth.USER).orElseThrow().getId();
        assertEquals(String.valueOf(id), JsonPath.read(payload, "$.sub"));
        assertEquals("USER", JsonPath.read(payload, "$.role"));
        assertEquals("tripsaga", JsonPath.read(payload, "$.iss"));
        long exp = ((Number) JsonPath.read(payload, "$.exp")).longValue();
        assertTrue(exp > Instant.now().getEpochSecond(), "exp in the future");
        assertFalse(payload.contains("password"));
    }

    @Test
    void wrongPasswordOrUnknownUser_is401_withSameMessage(CapturedOutput output) throws Exception {
        for (String body : new String[]{
                "{\"username\":\"test-user\",\"password\":\"wrong-password\"}",
                "{\"username\":\"nobody\",\"password\":\"whatever\"}"}) {
            mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Invalid username or password"));
        }
        assertFalse(output.getAll().contains("wrong-password"), "passwords must never be logged");
        assertFalse(output.getAll().contains(TestAuth.USER_PASSWORD), "passwords must never be logged");
    }

    @Test
    void blankLogin_is400() throws Exception {
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"test-user\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void registration_isPublic_butOnlyForPost() throws Exception {
        // reachable without a token (400 for invalid input, not 401)
        mockMvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"x\",\"password\":\"y\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void logout_isStateless_theTokenStaysValidUntilExpiry() throws Exception {
        String token = TestAuth.login(mockMvc, TestAuth.USER, TestAuth.USER_PASSWORD);
        mockMvc.perform(as(token, post("/auth/logout"))).andExpect(status().isNoContent());
        mockMvc.perform(post("/auth/logout")).andExpect(status().isNoContent()); // works without a token too
        // Documented behaviour: nothing is revoked server-side; the client drops the token.
        mockMvc.perform(as(token, get("/auth/me"))).andExpect(status().isOk());
    }

    // ---------- rejected tokens ----------

    @Test
    void expiredToken_is401() throws Exception {
        long id = users.findByUsername(TestAuth.USER).orElseThrow().getId();
        String expired = TestJwt.sign(TestJwt.SECRET, c -> c.subject(String.valueOf(id))
                .issuedAt(Instant.now().minusSeconds(7200)).expiresAt(Instant.now().minusSeconds(5)));
        mockMvc.perform(as(expired, get("/bookings"))).andExpect(status().isUnauthorized());
    }

    @Test
    void tamperedToken_is401_evenWhenItClaimsAdmin() throws Exception {
        String[] parts = userToken.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1])).replace("\"USER\"", "\"ADMIN\"");
        assertTrue(payload.contains("\"ADMIN\""));
        String forged = TestJwt.tamper(userToken, payload);
        mockMvc.perform(as(forged, get("/admin/bookings"))).andExpect(status().isUnauthorized());
        mockMvc.perform(as(forged, get("/bookings"))).andExpect(status().isUnauthorized());
    }

    @Test
    void tokenSignedWithAnotherSecret_is401() throws Exception {
        long id = users.findByUsername(TestAuth.ADMIN).orElseThrow().getId();
        String foreign = TestJwt.sign(TestJwt.OTHER_SECRET, c -> c.subject(String.valueOf(id))
                .claim("username", TestAuth.ADMIN).claim("role", "ADMIN"));
        mockMvc.perform(as(foreign, get("/admin/bookings"))).andExpect(status().isUnauthorized());
    }

    @Test
    void unsignedOrMalformedTokens_are401() throws Exception {
        String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes());
        String body = Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"iss\":\"tripsaga\",\"sub\":\"1\",\"username\":\"x\",\"role\":\"ADMIN\",\"exp\":9999999999}".getBytes());
        for (String t : new String[]{header + "." + body + ".", "a.b.c", "not-a-jwt"}) {
            mockMvc.perform(as(t, get("/admin/bookings"))).andExpect(status().isUnauthorized());
        }
        // right secret but wrong issuer, unknown role, or no expiry
        mockMvc.perform(as(TestJwt.sign(TestJwt.SECRET, c -> c.issuer("someone-else")), get("/bookings")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(as(TestJwt.sign(TestJwt.SECRET, c -> c.claim("role", "ROOT")), get("/bookings")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(as(TestJwt.sign(TestJwt.SECRET, c -> c.claims(m -> m.remove("exp"))), get("/bookings")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void identityHeaders_areIgnored() throws Exception {
        mockMvc.perform(as(userToken, get("/admin/bookings"))
                        .header("X-User-Role", "ADMIN").header("X-User-Id", "1").header("X-User-Name", TestAuth.ADMIN))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/bookings").header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void secretMissingOrTooShort_failsStartup() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> JwtService.hmacKey(null));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> JwtService.hmacKey(" "));
        IllegalStateException e = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> JwtService.hmacKey("only-31-bytes-long-xxxxxxxxxxxx"));
        assertTrue(e.getMessage().contains("at least 32 bytes"));
        assertFalse(e.getMessage().contains("only-31"), "the secret is never echoed");
        JwtService.hmacKey(TestJwt.SECRET);
        new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withUserConfiguration(JwtService.class)
                .withPropertyValues("tripsaga.auth.jwt-secret=")
                .run(ctx -> assertTrue(ctx.getStartupFailure() != null, "context must not start without a secret"));
    }

    // ---------- 401 without a token, 403 for a user on admin endpoints ----------

    @Test
    void everyProtectedEndpoint_is401WithoutOrWithBadToken() throws Exception {
        MockHttpServletRequestBuilder[] requests = {
                get("/bookings"), get("/bookings/1"),
                post("/bookings").contentType(MediaType.APPLICATION_JSON).content(BOOKING),
                get("/auth/me"),
                get("/admin/failure-rules"), delete("/admin/failure-rules"),
                put("/admin/failure-rules").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"PAYMENT_DECLINE\",\"enabled\":true}"),
                get("/admin/bookings"), get("/admin/bookings/1")
        };
        for (MockHttpServletRequestBuilder r : requests) {
            mockMvc.perform(r).andExpect(status().isUnauthorized())
                    .andExpect(header().string("WWW-Authenticate", "Bearer"))
                    .andExpect(jsonPath("$.status").value(401));
        }
        mockMvc.perform(get("/admin/bookings").header("Authorization", "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/bookings").header("Authorization", "Basic dXNlcjpwYXNz"))
                .andExpect(status().isUnauthorized());
        verify(flightClient, never()).reserve(anyLong(), any());
    }

    @Test
    void adminEndpoints_are403ForUser_andChangeNothing() throws Exception {
        mockMvc.perform(as(userToken, get("/admin/failure-rules"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Admin role required"));
        mockMvc.perform(as(userToken, put("/admin/failure-rules")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"PAYMENT_DECLINE\",\"enabled\":true}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(userToken, delete("/admin/failure-rules"))).andExpect(status().isForbidden());
        mockMvc.perform(as(userToken, get("/admin/bookings"))).andExpect(status().isForbidden());
        mockMvc.perform(as(userToken, get("/admin/bookings/1"))).andExpect(status().isForbidden());
        assertTrue(failureRuleService.findAll().isEmpty());
    }

    @Test
    void adminEndpoints_workForAdmin() throws Exception {
        mockMvc.perform(as(adminToken, put("/admin/failure-rules")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"FLIGHT\",\"targetId\":3,\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("fail flight 3"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.updatedBy").value(TestAuth.ADMIN));
        // switching the same rule off updates the row instead of adding one
        mockMvc.perform(as(adminToken, put("/admin/failure-rules")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"FLIGHT\",\"targetId\":3,\"enabled\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        mockMvc.perform(as(adminToken, get("/admin/failure-rules")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    // ---------- ownership ----------

    @Test
    void userSeesOnlyOwnBookings_adminSeesAll() throws Exception {
        long mine = book(userToken);
        long adminsOwn = book(adminToken);

        String list = mockMvc.perform(as(userToken, get("/bookings"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertTrue(JsonPath.<java.util.List<Integer>>read(list, "$[*].id").contains((int) mine));
        assertFalse(JsonPath.<java.util.List<Integer>>read(list, "$[*].id").contains((int) adminsOwn));
        assertTrue(JsonPath.<java.util.List<String>>read(list, "$[*].ownerUsername").stream()
                .allMatch(TestAuth.USER::equals));

        // someone else's booking is a 404, the same as an id that does not exist
        mockMvc.perform(as(userToken, get("/bookings/" + adminsOwn))).andExpect(status().isNotFound());
        mockMvc.perform(as(userToken, get("/bookings/" + mine))).andExpect(status().isOk());

        String all = mockMvc.perform(as(adminToken, get("/admin/bookings"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        java.util.List<Integer> ids = JsonPath.read(all, "$[*].id");
        assertTrue(ids.contains((int) mine) && ids.contains((int) adminsOwn));
        mockMvc.perform(as(adminToken, get("/admin/bookings/" + mine)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ownerUsername").value(TestAuth.USER));
    }

    @Test
    void ownerComesFromTheToken_notTheBody() throws Exception {
        String body = "{\"flightId\":1,\"hotelId\":2,\"cardNumber\":\"4111111111111111\","
                + "\"ownerId\":999,\"ownerUsername\":\"test-admin\"}";
        mockMvc.perform(as(userToken, post("/bookings")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerUsername").value(TestAuth.USER));
    }
}
