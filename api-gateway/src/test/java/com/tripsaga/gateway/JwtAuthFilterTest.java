package com.tripsaga.gateway;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.reactive.server.WebTestClient;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Eureka is off in tests, so a request the filter lets through reaches routing and gets 503
 * (no instance). 401/403 therefore prove the filter stopped it before any service was called.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class JwtAuthFilterTest {

    static final String SECRET = "test-only-jwt-secret-0123456789abcdef"; // same as test config

    @Autowired private WebTestClient client;

    static String token(String secret, Consumer<JwtClaimsSet.Builder> claims) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder b = JwtClaimsSet.builder().issuer("tripsaga").subject("1")
                .claim("username", "someone").claim("role", "USER")
                .issuedAt(now).expiresAt(now.plusSeconds(600));
        claims.accept(b);
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        return new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), b.build())).getTokenValue();
    }

    static String user() { return token(SECRET, c -> { }); }
    static String admin() { return token(SECRET, c -> c.claim("role", "ADMIN")); }

    private WebTestClient.ResponseSpec call(String method, String path, String token) {
        var spec = client.method(HttpMethod.valueOf(method)).uri(path);
        if (token != null) spec = spec.header("Authorization", "Bearer " + token);
        return spec.exchange();
    }

    @Test
    void missingToken_is401() {
        call("GET", "/api/bookings", null).expectStatus().isUnauthorized()
                .expectHeader().valueEquals("WWW-Authenticate", "Bearer")
                .expectBody().jsonPath("$.status").isEqualTo(401);
        call("GET", "/api/admin/bookings", null).expectStatus().isUnauthorized();
        call("GET", "/api/wallet", null).expectStatus().isUnauthorized();
        client.get().uri("/api/bookings").header("Authorization", "Basic dXNlcjpwYXNz").exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void expiredToken_is401() {
        String t = token(SECRET, c -> c.issuedAt(Instant.now().minusSeconds(7200)).expiresAt(Instant.now().minusSeconds(5)));
        call("GET", "/api/bookings", t).expectStatus().isUnauthorized();
    }

    @Test
    void tamperedToken_is401() {
        String[] p = user().split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(p[1])).replace("\"USER\"", "\"ADMIN\"");
        assertTrue(payload.contains("ADMIN"));
        String forged = p[0] + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes()) + "." + p[2];
        call("GET", "/api/admin/bookings", forged).expectStatus().isUnauthorized();
    }

    @Test
    void wrongSecret_is401() {
        call("GET", "/api/admin/bookings", token("a-completely-different-secret-0123456789", c -> c.claim("role", "ADMIN")))
                .expectStatus().isUnauthorized();
    }

    @Test
    void badClaims_or_unsigned_are401() {
        call("GET", "/api/bookings", token(SECRET, c -> c.issuer("elsewhere"))).expectStatus().isUnauthorized();
        call("GET", "/api/bookings", token(SECRET, c -> c.claim("role", "ROOT"))).expectStatus().isUnauthorized();
        call("GET", "/api/bookings", token(SECRET, c -> c.claims(m -> m.remove("exp")))).expectStatus().isUnauthorized();
        String none = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes()) + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"iss\":\"tripsaga\",\"sub\":\"1\",\"role\":\"ADMIN\",\"exp\":9999999999}".getBytes()) + ".";
        call("GET", "/api/admin/bookings", none).expectStatus().isUnauthorized();
        call("GET", "/api/bookings", "garbage").expectStatus().isUnauthorized();
    }

    @Test
    void userCallingAdmin_is403_adminPasses() {
        call("GET", "/api/admin/bookings", user()).expectStatus().isForbidden()
                .expectBody().jsonPath("$.message").isEqualTo("Admin role required");
        call("DELETE", "/api/admin/failure-rules", user()).expectStatus().isForbidden();
        // a USER token plus a forged role header is still a USER
        client.get().uri("/api/admin/bookings").header("Authorization", "Bearer " + user())
                .header("X-User-Role", "ADMIN").exchange().expectStatus().isForbidden();
        call("GET", "/api/admin/bookings", admin()).expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        call("GET", "/api/bookings", user()).expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void publicCalls_needNoToken() {
        call("POST", "/api/auth/login", null).expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        call("POST", "/api/auth/register", null).expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        call("POST", "/api/auth/logout", null).expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        call("GET", "/api/flights", null).expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        call("GET", "/api/hotels/1", null).expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        call("GET", "/api/auth/me", null).expectStatus().isUnauthorized();
    }

    @Test
    void secretMissingOrTooShort_failsStartup() {
        assertThrows(IllegalStateException.class, () -> JwtAuthFilter.hmacKey(null));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> JwtAuthFilter.hmacKey("short-secret"));
        assertTrue(e.getMessage().contains("at least 32 bytes"));
        assertFalse(e.getMessage().contains("short-secret"));
        new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withUserConfiguration(JwtAuthFilter.class).withPropertyValues("tripsaga.auth.jwt-secret=too-short")
                .run(ctx -> assertTrue(ctx.getStartupFailure() != null));
    }
}
