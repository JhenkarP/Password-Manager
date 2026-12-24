package com.PasswordManager.Backend.controller;

import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.repository.UserRepository;
import com.PasswordManager.Backend.security.LoginAttemptService;
import com.PasswordManager.Backend.security.LoginRateLimiter;
import com.PasswordManager.Backend.security.MfaException;
import com.PasswordManager.Backend.security.MfaService;
import com.PasswordManager.Backend.security.SessionIssuer;
import com.fasterxml.jackson.databind.JsonNode;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import lombok.Data;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

/** Second step of sign-in for accounts that have a passkey. */
@RestController
@RequestMapping("/api/user/login")
public class LoginMfaController {

    /** Request body that identifies the pending sign-in. */
    @Data
    public static class PasskeyOptionsRequest {
        @NotBlank
        private String mfaToken;
    }

    /** Request body with the pending sign-in and the browser's signed passkey answer. */
    @Data
    public static class PasskeyVerifyRequest {
        @NotBlank
        private String mfaToken;
        @NotNull
        private JsonNode credential;
    }

    /** Request body with the pending sign-in and a recovery code. */
    @Data
    public static class RecoveryRequest {
        @NotBlank
        private String mfaToken;
        @NotBlank
        private String code;
    }

    private final MfaService mfa;
    private final SessionIssuer sessions;
    private final LoginAttemptService loginAttempts;
    private final LoginRateLimiter rateLimiter;
    private final UserRepository users;

    /** Receives the services this controller uses. */
    public LoginMfaController(
            MfaService mfa,
            SessionIssuer sessions,
            LoginAttemptService loginAttempts,
            LoginRateLimiter rateLimiter,
            UserRepository users) {
        this.mfa = mfa;
        this.sessions = sessions;
        this.loginAttempts = loginAttempts;
        this.rateLimiter = rateLimiter;
        this.users = users;
    }

    /** Returns the challenge the browser must sign with the user's passkey. */
    @PostMapping("/passkey/options")
    public ResponseEntity<?> options(@RequestBody @Valid PasskeyOptionsRequest request, HttpServletRequest http) {
        ResponseEntity<String> limited = limited(http);
        if (limited != null) {
            return limited;
        }
        try {
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                    .body(mfa.loginOptions(request.getMfaToken()));
        } catch (MfaException ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ex.getMessage());
        }
    }

    /** Verifies the signed passkey answer and, if it is valid, starts the session. */
    @PostMapping("/passkey/verify")
    public ResponseEntity<?> verify(
            @RequestBody @Valid PasskeyVerifyRequest request,
            HttpServletRequest http,
            HttpServletResponse response) {
        ResponseEntity<String> limited = limited(http);
        if (limited != null) {
            return limited;
        }
        return complete(() -> mfa.finishPasskeyLogin(request.getMfaToken(), request.getCredential().toString()),
                response);
    }

    /** Signs in with a one-time recovery code instead of a passkey. */
    @PostMapping("/recovery")
    public ResponseEntity<?> recovery(
            @RequestBody @Valid RecoveryRequest request, HttpServletRequest http, HttpServletResponse response) {
        ResponseEntity<String> limited = limited(http);
        if (limited != null) {
            return limited;
        }
        return complete(() -> mfa.finishRecoveryLogin(request.getMfaToken(), request.getCode()), response);
    }

    /** Runs the second-factor check. Success starts the session; failure counts toward the account lock. */
    private ResponseEntity<?> complete(
            java.util.function.Supplier<User> verification, HttpServletResponse response) {
        try {
            User user = verification.get();
            if (loginAttempts.isLocked(user)) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid username or password");
            }
            return ResponseEntity.ok(sessions.issue(user, response));
        } catch (MfaException ex) {
            // A failed second factor counts toward the same lockout as a wrong password.
            ex.failedUsername().flatMap(users::findByUsername).ifPresent(loginAttempts::recordFailure);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ex.getMessage());
        }
    }

    /** Returns a 429 response when the caller made too many second-step requests, or null when allowed. */
    private ResponseEntity<String> limited(HttpServletRequest http) {
        String key = "mfa:" + http.getRemoteAddr();
        if (rateLimiter.tryAcquire(key)) {
            return null;
        }
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(rateLimiter.secondsUntilAvailable(key)))
                .body("Too many attempts. Please try again later.");
    }
}
