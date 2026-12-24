package com.PasswordManager.Backend.util;

import java.util.List;
import java.util.Optional;

import com.nulabinc.zxcvbn.Zxcvbn;

/** Rules for new account passwords: length, no username inside, and hard to guess. */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;
    private static final int MIN_SCORE = 3;
    private static final Zxcvbn ZXCVBN = new Zxcvbn();

    /** Returns a user-facing reason when the password is unacceptable, or empty when it passes. */
    public static Optional<String> violation(String password, String username) {
        if (password == null || password.length() < MIN_LENGTH) {
            return Optional.of("Password must be at least " + MIN_LENGTH + " characters long.");
        }
        if (password.length() > MAX_LENGTH) {
            return Optional.of("Password must be at most " + MAX_LENGTH + " characters long.");
        }
        if (username != null && username.trim().length() >= 3
                && password.toLowerCase().contains(username.trim().toLowerCase())) {
            return Optional.of("Password must not contain your username.");
        }
        List<String> context = username == null ? List.of() : List.of(username);
        if (ZXCVBN.measure(password, context).getScore() < MIN_SCORE) {
            return Optional.of("Password is too easy to guess. Use a longer, more unique password or passphrase.");
        }
        return Optional.empty();
    }

    /** Not meant to be created: this class only has static methods. */
    private PasswordPolicy() {
    }
}
