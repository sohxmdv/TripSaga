package com.tripsaga.payment;

/** The verified caller of a /me/** or /admin/** request: taken from the JWT, never from a parameter or header. */
public record Caller(Long userId, String username, String role) {

    boolean isAdmin() {
        return "ADMIN".equals(role);
    }
}
