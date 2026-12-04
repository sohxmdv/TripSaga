package com.tripsaga.booking;

/** The authenticated caller of the current request. */
public record CurrentUser(Long id, String username, Role role) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
