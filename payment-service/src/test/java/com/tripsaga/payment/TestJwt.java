package com.tripsaga.payment;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/** Signs test tokens the way booking-service does. */
final class TestJwt {

    static final String SECRET = "test-only-jwt-secret-0123456789abcdef"; // same as test config

    private TestJwt() {
    }

    static String sign(String secret, long userId, String username, String role, Instant exp) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        JwtClaimsSet c = JwtClaimsSet.builder().issuer("tripsaga").subject(String.valueOf(userId))
                .claim("username", username).claim("role", role)
                .issuedAt(exp.minusSeconds(3600)).expiresAt(exp).build();
        return new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), c)).getTokenValue();
    }

    static String user(long id, String name) { return sign(SECRET, id, name, "USER", Instant.now().plusSeconds(600)); }
    static String admin() { return sign(SECRET, 1, "ops", "ADMIN", Instant.now().plusSeconds(600)); }
}
