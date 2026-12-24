package com.PasswordManager.Backend.security;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.repository.UserRepository;

/** On startup, creates or recovers the administrator account from the ADMIN_* settings. */
@Component
public class AdminBootstrap implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
    private static final String ADMIN_ROLE = "ROLE_ADMIN";
    private static final String RETIRED_DEFAULT_PASSWORD = "admin123";
    private static final int MIN_PASSWORD_LENGTH = 12;

    private final UserRepository users;
    private final BCryptPasswordEncoder encoder;
    private final MfaService mfaService;
    private final String username;
    private final String password;
    private final boolean reset;

    /** Receives the user repository, password encoder, passkey service and the administrator settings. */
    public AdminBootstrap(
            UserRepository users,
            BCryptPasswordEncoder encoder,
            MfaService mfaService,
            @Value("${ADMIN_USERNAME:}") String username,
            @Value("${ADMIN_PASSWORD:}") String password,
            @Value("${ADMIN_RESET_PASSWORD:false}") boolean reset) {
        this.users = users;
        this.encoder = encoder;
        this.mfaService = mfaService;
        this.username = username.trim();
        this.password = password;
        this.reset = reset;
    }

    /**
     * Applies the configured administrator, then refuses to start if any administrator still has the retired
     * default password. Logs a warning when no administrator exists.
     */
    @Override
    public void run(String... args) {
        if (!username.isEmpty() && !password.isEmpty()) {
            applyConfiguredAdmin();
        } else if (reset) {
            throw new IllegalStateException("ADMIN_RESET_PASSWORD requires ADMIN_USERNAME and ADMIN_PASSWORD");
        }

        boolean usesRetiredDefault = users.findByRole(ADMIN_ROLE).stream()
                .anyMatch(admin -> encoder.matches(RETIRED_DEFAULT_PASSWORD, admin.getPassword()));
        if (usesRetiredDefault) {
            throw new IllegalStateException("An administrator still uses the retired default password. "
                    + "Set ADMIN_USERNAME, a new ADMIN_PASSWORD, and ADMIN_RESET_PASSWORD=true for one start.");
        }

        if (users.findByRole(ADMIN_ROLE).isEmpty()) {
            log.warn("No administrator exists. Set ADMIN_USERNAME and ADMIN_PASSWORD to create one.");
        }
    }

    /** Creates the configured administrator, or resets their password and passkeys when a reset is requested. */
    private void applyConfiguredAdmin() {
        if (password.length() < MIN_PASSWORD_LENGTH || RETIRED_DEFAULT_PASSWORD.equals(password)) {
            throw new IllegalStateException("ADMIN_PASSWORD must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }

        Optional<User> existing = users.findByUsername(username);
        if (existing.isEmpty()) {
            User admin = new User();
            admin.setUsername(username);
            admin.setPassword(encoder.encode(password));
            admin.setRole(ADMIN_ROLE);
            users.save(admin);
            log.info("Administrator account created from environment settings.");
            return;
        }

        User admin = existing.get();
        if (!ADMIN_ROLE.equals(admin.getRole())) {
            throw new IllegalStateException("ADMIN_USERNAME belongs to a non-administrator account");
        }
        if (!reset) {
            return;
        }

        admin.setPassword(encoder.encode(password));
        admin.setRefreshToken(null);
        admin.setTokenIssuedAt(System.currentTimeMillis());
        admin.setFailedLoginAttempts(0);
        admin.setLockedUntil(null);
        users.save(admin);
        mfaService.resetAll(admin); // recovery from the server also covers a lost passkey
        log.warn("Administrator password was reset and existing sessions were invalidated. "
                + "Remove ADMIN_PASSWORD and ADMIN_RESET_PASSWORD before the next start.");
    }
}
