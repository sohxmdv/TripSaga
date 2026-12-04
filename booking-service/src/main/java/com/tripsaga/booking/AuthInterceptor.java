package com.tripsaga.booking;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Optional;

/**
 * Runs before every endpoint except login/logout (see WebConfig): no valid JWT (bad signature,
 * expired, wrong issuer, unknown role) = 401;
 * a non-admin on /admin/** = 403. The caller is then available to controllers as a CurrentUser parameter.
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    static final String ATTRIBUTE = CurrentUser.class.getName();

    private final JwtService jwtService;
    private final ObjectMapper objectMapper;

    public AuthInterceptor(JwtService jwtService, ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // Identity comes only from the verified JWT; X-User-* style headers are never read.
        Optional<CurrentUser> user = jwtService.verify(bearerToken(request));
        if (user.isEmpty()) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            return reject(response, 401, "Login required");
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if ((path.equals("/admin") || path.startsWith("/admin/")) && !user.get().isAdmin()) {
            return reject(response, 403, "Admin role required");
        }
        request.setAttribute(ATTRIBUTE, user.get());
        return true;
    }

    private boolean reject(HttpServletResponse response, int status, String message) throws Exception {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), new ErrorResponse(status, message));
        return false;
    }

    static String bearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || header.length() <= 7 || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        return header.substring(7).trim();
    }
}
