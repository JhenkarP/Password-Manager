package com.PasswordManager.Backend.controller;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.PasswordManager.Backend.model.PasskeyCredential;
import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.security.LoginRateLimiter;
import com.PasswordManager.Backend.security.MfaException;
import com.PasswordManager.Backend.security.MfaService;
import com.PasswordManager.Backend.service.UserService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** Lets a signed-in user manage the passkeys and recovery codes protecting their account. */
@RestController
@RequestMapping("/api/passkeys")
public class PasskeyController {

    @Data
    public static class PasswordRequest {
        @NotBlank
        private String currentPassword;
    }

    @Data
    public static class FinishRequest {
        @NotBlank
        private String ceremonyId;
        @NotNull
        private JsonNode credential;
        private String nickname;
    }

    public record PasskeyView(Long id, String nickname, Instant createdAt, Instant lastUsedAt) {
        static PasskeyView of(PasskeyCredential p) {
            return new PasskeyView(p.getId(), p.getNickname(), p.getCreatedAt(), p.getLastUsedAt());
        }
    }

    private final MfaService mfa;
    private final UserService users;
    private final BCryptPasswordEncoder passwordEncoder;
    private final LoginRateLimiter rateLimiter;
    private final ObjectMapper json;

    public PasskeyController(
            MfaService mfa,
            UserService users,
            BCryptPasswordEncoder passwordEncoder,
            LoginRateLimiter rateLimiter,
            ObjectMapper json) {
        this.mfa = mfa;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
        this.json = json;
    }

    @GetMapping
    public ResponseEntity<?> list() {
        User user = currentUser();
        return ResponseEntity.ok(Map.of(
                "passkeys", mfa.list(user).stream().map(PasskeyView::of).toList(),
                "recoveryCodesRemaining", mfa.remainingRecoveryCodes(user)));
    }

    @PostMapping("/register/options")
    public ResponseEntity<?> registrationOptions(@RequestBody @Valid PasswordRequest request)
            throws JsonProcessingException {
        User user = currentUser();
        ResponseEntity<String> denied = checkPassword(user, request.getCurrentPassword());
        if (denied != null) {
            return denied;
        }
        MfaService.RegistrationStart start = mfa.startRegistration(user);
        return ResponseEntity.ok(Map.of(
                "ceremonyId", start.ceremonyId(),
                "options", json.readTree(start.optionsJson())));
    }

    @PostMapping("/register/verify")
    public ResponseEntity<?> registrationVerify(@RequestBody @Valid FinishRequest request) {
        User user = currentUser();
        try {
            MfaService.FinishedRegistration done = mfa.finishRegistration(
                    user, request.getCeremonyId(), request.getCredential().toString(), request.getNickname());
            return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                    "passkey", PasskeyView.of(done.passkey()),
                    "recoveryCodes", done.recoveryCodes()));
        } catch (MfaException ex) {
            return ResponseEntity.badRequest().body(ex.getMessage());
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> remove(@PathVariable Long id, @RequestBody @Valid PasswordRequest request) {
        User user = currentUser();
        ResponseEntity<String> denied = checkPassword(user, request.getCurrentPassword());
        if (denied != null) {
            return denied;
        }
        try {
            mfa.removePasskey(user, id);
            return ResponseEntity.ok("Passkey removed.");
        } catch (MfaException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ex.getMessage());
        }
    }

    @PostMapping("/recovery-codes")
    public ResponseEntity<?> regenerateRecoveryCodes(@RequestBody @Valid PasswordRequest request) {
        User user = currentUser();
        ResponseEntity<String> denied = checkPassword(user, request.getCurrentPassword());
        if (denied != null) {
            return denied;
        }
        try {
            List<String> codes = mfa.regenerateRecoveryCodes(user);
            return ResponseEntity.ok(Map.of("recoveryCodes", codes));
        } catch (MfaException ex) {
            return ResponseEntity.badRequest().body(ex.getMessage());
        }
    }

    private User currentUser() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return users.findByUsername(username).orElseThrow();
    }

    /** Sensitive changes need the password again, even with a valid session. */
    private ResponseEntity<String> checkPassword(User user, String password) {
        String key = "password:" + user.getUsername();
        if (!rateLimiter.tryAcquire(key)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(rateLimiter.secondsUntilAvailable(key)))
                    .body("Too many attempts. Please try again later.");
        }
        if (!passwordEncoder.matches(password, user.getPassword())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Current password is incorrect.");
        }
        return null;
    }
}
