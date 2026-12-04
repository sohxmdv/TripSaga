package com.tripsaga.booking;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * POST /auth/register creates a traveller account and signs it in; POST /auth/login issues a JWT. Logout is stateless: the client drops the
 * token; the token itself stays valid until its exp (AUTH_TOKEN_TTL, default 1h).
 */
@RestController
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    public record LoginRequest(String username, String password) {
        @Override
        public String toString() {
            return "LoginRequest[username=" + username + ", password=****]";
        }
    }

    public record LoginResponse(String token, Instant expiresAt, String username, Role role) {
    }

    public record MeResponse(String username, Role role) {
    }

    @PostMapping("/auth/login")
    public LoginResponse login(@RequestBody LoginRequest request) {
        if (request == null) {
            throw new BadRequestException("Request body is required");
        }
        AuthService.LoginResult r = authService.login(request.username(), request.password());
        return new LoginResponse(r.token().token(), r.token().expiresAt(), r.user().username(), r.user().role());
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public LoginResponse register(@RequestBody LoginRequest request) {
        if (request == null) {
            throw new BadRequestException("Request body is required");
        }
        AuthService.LoginResult r = authService.register(request.username(), request.password());
        return new LoginResponse(r.token().token(), r.token().expiresAt(), r.user().username(), r.user().role());
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout() {
        // Nothing to revoke: tokens are not stored. Kept so clients have one call for "sign out".
    }

    @GetMapping("/auth/me")
    public MeResponse me(CurrentUser user) {
        return new MeResponse(user.username(), user.role());
    }
}
