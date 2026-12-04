package com.tripsaga.flight;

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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;

/**
 * /admin/** needs a valid ADMIN JWT (same JWT_SECRET as booking-service and the gateway), checked
 * here too, so the admin API is protected even if someone reaches this port directly.
 * Identity headers are never read. Reserve/release stay internal and are not covered here.
 */
@Component
public class AdminAuthInterceptor implements HandlerInterceptor {

    private final NimbusJwtDecoder decoder;

    public AdminAuthInterceptor(@Value("${tripsaga.auth.jwt-secret:}") String secret) {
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
        String h = request.getHeader(HttpHeaders.AUTHORIZATION);
        Jwt jwt = null;
        if (h != null && h.length() > 7 && h.regionMatches(true, 0, "Bearer ", 0, 7)) {
            try {
                jwt = decoder.decode(h.substring(7).trim());
            } catch (JwtException e) {
                jwt = null;
            }
        }
        if (jwt == null) {
            return reject(response, 401, "Login required");
        }
        if (!"ADMIN".equals(jwt.getClaimAsString("role"))) {
            return reject(response, 403, "Admin role required");
        }
        request.setAttribute("adminUsername", jwt.getClaimAsString("username"));
        return true;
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
