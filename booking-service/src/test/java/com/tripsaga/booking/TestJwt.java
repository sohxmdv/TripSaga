package com.tripsaga.booking;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.function.Consumer;

/** Builds JWTs the way an attacker or a stale client might, to test rejection. */
final class TestJwt {

    static final String SECRET = "test-only-jwt-secret-0123456789abcdef"; // same as test config
    static final String OTHER_SECRET = "a-completely-different-secret-0123456789";

    private TestJwt() {
    }

    static String sign(String secret, Consumer<JwtClaimsSet.Builder> claims) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        Instant now = Instant.now();
        JwtClaimsSet.Builder b = JwtClaimsSet.builder().issuer("tripsaga").subject("1")
                .claim("username", TestAuth.USER).claim("role", "USER")
                .issuedAt(now).expiresAt(now.plusSeconds(600));
        claims.accept(b);
        return new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), b.build())).getTokenValue();
    }

    /** Same header and signature, payload swapped: the signature no longer matches. */
    static String tamper(String token, String newPayloadJson) {
        String[] parts = token.split("\\.");
        String payload = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(newPayloadJson.getBytes(StandardCharsets.UTF_8));
        return parts[0] + "." + payload + "." + parts[2];
    }
}
