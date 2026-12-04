package com.tripsaga.flight;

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

    static String sign(String secret, String role, Instant exp) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        JwtClaimsSet c = JwtClaimsSet.builder().issuer("tripsaga").subject("1").claim("username", "t-" + role)
                .claim("role", role).issuedAt(exp.minusSeconds(3600)).expiresAt(exp).build();
        return new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), c)).getTokenValue();
    }

    static String admin() { return sign(SECRET, "ADMIN", Instant.now().plusSeconds(600)); }
    static String user() { return sign(SECRET, "USER", Instant.now().plusSeconds(600)); }
}
