package com.PasswordManager.Backend.security;

import java.util.Optional;

/** A second-factor step failed or expired. The message is safe to show to the user. */
public class MfaException extends RuntimeException {

    private final String failedUsername;

    /** Creates a failure that does not count toward any account lockout. */
    public MfaException(String message) {
        this(message, null);
    }

    /** @param failedUsername set when this failure should count toward that account's lockout */
    public MfaException(String message, String failedUsername) {
        super(message);
        this.failedUsername = failedUsername;
    }

    /** The username whose lockout counter should increase, when this failure should count toward one. */
    public Optional<String> failedUsername() {
        return Optional.ofNullable(failedUsername);
    }
}
