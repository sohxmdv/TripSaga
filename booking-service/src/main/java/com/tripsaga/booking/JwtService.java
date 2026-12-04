package com.tripsaga.booking;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Issues and verifies signed JWTs (HS256) through Spring Security's Nimbus support: no hand-written
 * signing or parsing. Claims: iss=tripsaga, sub=user id, username, role, iat, exp, jti.
 * The api-gateway verifies the same tokens with the same JWT_SECRET.
 */
@Component
public class JwtService {

    static final String ISSUER = "tripsaga";
    static final int MIN_SECRET_BYTES = 32;

    private final JwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final Duration ttl;

    public JwtService(@Value("${tripsaga.auth.jwt-secret:}") String secret,
                      @Value("${tripsaga.auth.token-ttl:1h}") Duration ttl) {
        SecretKey key = hmacKey(secret);
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        this.decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ZERO),
                new JwtIssuerValidator(ISSUER),
                new JwtClaimValidator<Object>("exp", Objects::nonNull)));
        this.ttl = ttl;
    }

    /** Fails startup with a clear message when JWT_SECRET is missing or too short for HS256. */
    static SecretKey hmacKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET is not set: add it to the root .env (see .env.example)");
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT_SECRET is too short: it needs at least " + MIN_SECRET_BYTES
                    + " bytes (256 bits) for HS256, got " + bytes.length);
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    public record Issued(String token, Instant expiresAt) {
    }

    public Issued issue(CurrentUser user) {
        Instant now = Instant.now();
        Instant exp = now.plus(ttl);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(user.id()))
                .claim("username", user.username())
                .claim("role", user.role().name())
                .issuedAt(now)
                .expiresAt(exp)
                .id(UUID.randomUUID().toString())
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new Issued(token, exp);
    }

    /** The caller, if the token has a valid signature, has not expired and carries a known role. */
    public Optional<CurrentUser> verify(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Jwt jwt = decoder.decode(token);
            Long id = Long.valueOf(jwt.getSubject());
            String username = jwt.getClaimAsString("username");
            Role role = Role.valueOf(jwt.getClaimAsString("role"));
            if (username == null || username.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(new CurrentUser(id, username, role));
        } catch (JwtException | IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }
}
