package com.tripsaga.payment;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.Set;

/**
 * /me/** needs a valid login JWT (USER or ADMIN); /admin/** needs ADMIN. Same JWT_SECRET as
 * booking-service and the gateway. The caller (user id = the token's subject) is handed to the
 * controller; identity headers are never read. The internal endpoints (POST /payments, refunds,
 * /wallets/**) are not covered: the gateway has no route to them.
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    static final String ATTRIBUTE = Caller.class.getName();
    private static final Set<String> ROLES = Set.of("USER", "ADMIN");

    private final NimbusJwtDecoder decoder;

    public AuthInterceptor(@Value("${tripsaga.auth.jwt-secret:}") String secret) {
        if (secret == null || secret.isBlank() || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET is missing or shorter than 32 bytes: set it in the root .env");
        }
        decoder = NimbusJwtDecoder.withSecretKey(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(Duration.ZERO),
                new JwtIssuerValidator("tripsaga"), new JwtClaimValidator<Object>("exp", Objects::nonNull)));
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Caller caller = verify(request.getHeader(HttpHeaders.AUTHORIZATION));
        if (caller == null) {
            return reject(response, 401, "Login required");
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if ((path.equals("/admin") || path.startsWith("/admin/")) && !caller.isAdmin()) {
            return reject(response, 403, "Admin role required");
        }
        request.setAttribute(ATTRIBUTE, caller);
        return true;
    }

    private Caller verify(String header) {
        if (header == null || header.length() <= 7 || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        try {
            Jwt jwt = decoder.decode(header.substring(7).trim());
            String role = jwt.getClaimAsString("role");
            if (role == null || !ROLES.contains(role)) {
                return null;
            }
            return new Caller(Long.valueOf(jwt.getSubject()), jwt.getClaimAsString("username"), role);
        } catch (JwtException | IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }

    private static boolean reject(HttpServletResponse response, int status, String message) throws Exception {
        response.setStatus(status);
        if (status == 401) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        response.setContentType("application/json");
        response.getWriter().write("{\"status\":" + status + ",\"message\":\"" + message + "\"}");
        return false;
    }
}
