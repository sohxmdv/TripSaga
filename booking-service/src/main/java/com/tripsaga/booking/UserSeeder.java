package com.tripsaga.booking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates (or updates) the two demo accounts at startup from configuration, normally the
 * SEED_* variables in .env. An account whose username or password is not configured is not
 * created. Passwords are never logged.
 */
@Component
public class UserSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UserSeeder.class);

    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final String userName;
    private final String userPassword;
    private final String adminName;
    private final String adminPassword;

    public UserSeeder(AppUserRepository users, PasswordEncoder encoder,
                      @Value("${tripsaga.seed.user.username:}") String userName,
                      @Value("${tripsaga.seed.user.password:}") String userPassword,
                      @Value("${tripsaga.seed.admin.username:}") String adminName,
                      @Value("${tripsaga.seed.admin.password:}") String adminPassword) {
        this.users = users;
        this.encoder = encoder;
        this.userName = userName;
        this.userPassword = userPassword;
        this.adminName = adminName;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed(userName, userPassword, Role.USER, "SEED_USER_USERNAME / SEED_USER_PASSWORD");
        seed(adminName, adminPassword, Role.ADMIN, "SEED_ADMIN_USERNAME / SEED_ADMIN_PASSWORD");
    }

    private void seed(String username, String password, Role role, String variables) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            log.warn("{} account not seeded: set {} (see .env.example)", role, variables);
            return;
        }
        String name = username.trim();
        users.findByUsername(name).ifPresentOrElse(existing -> {
            if (existing.getRole() != role || !encoder.matches(password, existing.getPasswordHash())) {
                existing.update(encoder.encode(password), role);
                users.save(existing);
                log.info("{} account '{}' updated from configuration", role, name);
            }
        }, () -> {
            users.save(new AppUser(name, encoder.encode(password), role));
            log.info("{} account '{}' created", role, name);
        });
    }
}
