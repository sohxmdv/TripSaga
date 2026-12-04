package com.tripsaga.gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Runs on every routed request (unrouted paths are still 404):
 * 1. removes any client-supplied identity headers, so nothing downstream can be fooled by them;
 * 2. lets through only the public calls (login, logout, GET flights/hotels);
 * 3. everything else needs a JWT with a valid HS256 signature (JWT_SECRET), issuer "tripsaga",
 *    an unexpired exp and role USER or ADMIN, else 401; /api/admin/** needs ADMIN, else 403.
 * booking-service verifies the same token again; the gateway does not pass identity on in headers.
 */
@Component
public class JwtAuthFilter implements GlobalFilter, Ordered {

    static final int MIN_SECRET_BYTES = 32;
    private static final Set<String> ROLES = Set.of("USER", "ADMIN");
    private static final List<String> IDENTITY_PREFIXES = List.of("x-user", "x-auth", "x-role", "x-forwarded-user", "x-remote-user");

    private final NimbusReactiveJwtDecoder decoder;

    public JwtAuthFilter(@Value("${tripsaga.auth.jwt-secret:}") String secret) {
        this.decoder = NimbusReactiveJwtDecoder.withSecretKey(hmacKey(secret)).macAlgorithm(MacAlgorithm.HS256).build();
        this.decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ZERO),
                new JwtIssuerValidator("tripsaga"),
                new JwtClaimValidator<Object>("exp", Objects::nonNull)));
    }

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

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest().mutate().headers(h -> {
            List<String> drop = h.keySet().stream()
                    .filter(n -> IDENTITY_PREFIXES.stream().anyMatch(n.toLowerCase(Locale.ROOT)::startsWith)).toList();
            drop.forEach(h::remove);
        }).build();
        ServerWebExchange cleaned = exchange.mutate().request(request).build();

        String path = request.getPath().pathWithinApplication().value();
        HttpMethod method = request.getMethod();
        if (isPublic(method, path)) {
            return chain.filter(cleaned);
        }
        String token = bearer(request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
        if (token == null) {
            return reject(cleaned.getResponse(), HttpStatus.UNAUTHORIZED, "Login required");
        }
        return decoder.decode(token)
                .map(Optional::of)
                .onErrorResume(JwtException.class, e -> Mono.just(Optional.empty()))
                .flatMap(jwt -> {
                    String role = jwt.map(j -> j.getClaimAsString("role")).orElse(null);
                    if (jwt.isEmpty() || role == null || !ROLES.contains(role) || !hasSubject(jwt.get())) {
                        return reject(cleaned.getResponse(), HttpStatus.UNAUTHORIZED, "Login required");
                    }
                    if ((path.equals("/api/admin") || path.startsWith("/api/admin/")) && !"ADMIN".equals(role)) {
                        return reject(cleaned.getResponse(), HttpStatus.FORBIDDEN, "Admin role required");
                    }
                    return chain.filter(cleaned);
                });
    }

    private static boolean hasSubject(Jwt jwt) {
        return jwt.getSubject() != null && !jwt.getSubject().isBlank();
    }

    static boolean isPublic(HttpMethod method, String path) {
        if (HttpMethod.POST.equals(method) && (path.equals("/api/auth/login") || path.equals("/api/auth/register")
                || path.equals("/api/auth/logout"))) {
            return true;
        }
        return HttpMethod.GET.equals(method) && (path.equals("/api/flights") || path.startsWith("/api/flights/")
                || path.equals("/api/hotels") || path.startsWith("/api/hotels/"));
    }

    private static String bearer(String header) {
        if (header == null || header.length() <= 7 || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        String t = header.substring(7).trim();
        return t.isEmpty() ? null : t;
    }

    private static Mono<Void> reject(ServerHttpResponse response, HttpStatus status, String message) {
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        if (status == HttpStatus.UNAUTHORIZED) {
            response.getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        byte[] body = ("{\"status\":" + status.value() + ",\"message\":\"" + message + "\"}").getBytes(StandardCharsets.UTF_8);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(body)));
    }
}
