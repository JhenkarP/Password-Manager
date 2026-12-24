package com.PasswordManager.Backend.security;

import java.util.Optional;

/** A second-factor step failed or expired. The message is safe to show to the user. */
public class MfaException extends RuntimeException {

    private final String failedUsername;

    public MfaException(String message) {
        this(message, null);
    }

    /** @param failedUsername set when this failure should count toward that account's lockout */
    public MfaException(String message, String failedUsername) {
        super(message);
        this.failedUsername = failedUsername;
    }

    public Optional<String> failedUsername() {
        return Optional.ofNullable(failedUsername);
    }
}
