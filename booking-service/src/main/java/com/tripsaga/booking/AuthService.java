package com.tripsaga.booking;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Login checks the BCrypt hash and issues a signed JWT. Tokens are stateless: nothing is stored,
 * so a token stays valid until it expires (see the logout note in the README).
 */
@Service
public class AuthService {

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    /** Compared against when the username is unknown, so both cases take about as long. */
    private final String dummyHash;

    public AuthService(AppUserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        byte[] random = new byte[16];
        new SecureRandom().nextBytes(random);
        this.dummyHash = passwordEncoder.encode(HexFormat.of().formatHex(random));
    }

    public record LoginResult(JwtService.Issued token, CurrentUser user) {
    }

    /** 3 to 30 letters, digits, dot, dash or underscore, starting with a letter or digit. */
    static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{2,29}");
    static final int MIN_PASSWORD = 8;
    /** BCrypt ignores everything past 72 bytes, so longer passwords are refused rather than cut. */
    static final int MAX_PASSWORD_BYTES = 72;

    /**
     * Creates a traveller account (role USER: nobody can sign up as ADMIN) and signs it in.
     * Usernames are unique ignoring case, so "Maya" cannot be taken once "maya" exists.
     */
    public LoginResult register(String username, String password) {
        String name = username == null ? "" : username.trim();
        if (!USERNAME.matcher(name).matches()) {
            throw new BadRequestException("Username must be 3 to 30 characters: letters, digits, dot, dash or underscore, starting with a letter or digit");
        }
        if (password == null || password.length() < MIN_PASSWORD) {
            throw new BadRequestException("Password must be at least " + MIN_PASSWORD + " characters");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new BadRequestException("Password is too long (at most " + MAX_PASSWORD_BYTES + " bytes)");
        }
        if (password.isBlank()) {
            throw new BadRequestException("Password cannot be only spaces");
        }
        if (users.existsByUsernameIgnoreCase(name)) {
            throw new ConflictException("That username is taken");
        }
        AppUser saved;
        try {
            saved = users.saveAndFlush(new AppUser(name, passwordEncoder.encode(password), Role.USER));
        } catch (DataIntegrityViolationException e) { // two sign-ups for the same name at once
            throw new ConflictException("That username is taken");
        }
        CurrentUser user = new CurrentUser(saved.getId(), saved.getUsername(), saved.getRole());
        return new LoginResult(jwtService.issue(user), user);
    }

    public LoginResult login(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            throw new BadRequestException("username and password are required");
        }
        Optional<AppUser> found = users.findByUsername(username.trim());
        boolean ok = passwordEncoder.matches(password, found.map(AppUser::getPasswordHash).orElse(dummyHash));
        if (found.isEmpty() || !ok) {
            throw new UnauthorizedException("Invalid username or password");
        }
        AppUser u = found.get();
        CurrentUser user = new CurrentUser(u.getId(), u.getUsername(), u.getRole());
        return new LoginResult(jwtService.issue(user), user);
    }
}
