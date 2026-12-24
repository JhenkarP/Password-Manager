package com.PasswordManager.Backend.security;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.PasswordManager.Backend.model.PasskeyCredential;
import com.PasswordManager.Backend.model.RecoveryCode;
import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.repository.PasskeyCredentialRepository;
import com.PasswordManager.Backend.repository.RecoveryCodeRepository;
import com.PasswordManager.Backend.repository.UserRepository;
import com.PasswordManager.Backend.util.TokenHasher;
import com.yubico.webauthn.AssertionRequest;
import com.yubico.webauthn.AssertionResult;
import com.yubico.webauthn.FinishAssertionOptions;
import com.yubico.webauthn.FinishRegistrationOptions;
import com.yubico.webauthn.RegistrationResult;
import com.yubico.webauthn.RelyingParty;
import com.yubico.webauthn.StartAssertionOptions;
import com.yubico.webauthn.StartRegistrationOptions;
import com.yubico.webauthn.data.AuthenticatorAssertionResponse;
import com.yubico.webauthn.data.AuthenticatorAttestationResponse;
import com.yubico.webauthn.data.AuthenticatorSelectionCriteria;
import com.yubico.webauthn.data.ClientAssertionExtensionOutputs;
import com.yubico.webauthn.data.ClientRegistrationExtensionOutputs;
import com.yubico.webauthn.data.PublicKeyCredential;
import com.yubico.webauthn.data.PublicKeyCredentialCreationOptions;
import com.yubico.webauthn.data.ResidentKeyRequirement;
import com.yubico.webauthn.data.UserIdentity;
import com.yubico.webauthn.data.UserVerificationRequirement;
import com.yubico.webauthn.exception.AssertionFailedException;
import com.yubico.webauthn.exception.RegistrationFailedException;

/** Passkeys as a second sign-in factor, plus one-time recovery codes for a lost passkey. */
@Service
public class MfaService {

    static final long CEREMONY_TTL_MILLIS = 5 * 60 * 1000L;
    static final int MAX_PENDING = 10_000;
    static final int MAX_SECOND_FACTOR_ATTEMPTS = 5;
    static final int RECOVERY_CODE_COUNT = 10;
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 16;

    public record RegistrationStart(String ceremonyId, String optionsJson) {
    }

    public record FinishedRegistration(PasskeyCredential passkey, List<String> recoveryCodes) {
    }

    private static final class PendingLogin {
        final String username;
        final AtomicInteger attemptsLeft = new AtomicInteger(MAX_SECOND_FACTOR_ATTEMPTS);
        volatile AssertionRequest assertion;

        PendingLogin(String username) {
            this.username = username;
        }
    }

    private record RegistrationCeremony(String username, PublicKeyCredentialCreationOptions options) {
    }

    private final RelyingParty relyingParty;
    private final UserRepository users;
    private final PasskeyCredentialRepository passkeys;
    private final RecoveryCodeRepository recoveryCodes;
    private final SecureRandom random = new SecureRandom();
    private final ExpiringStore<PendingLogin> pendingLogins =
            new ExpiringStore<>(CEREMONY_TTL_MILLIS, MAX_PENDING, System::currentTimeMillis);
    private final ExpiringStore<RegistrationCeremony> registrations =
            new ExpiringStore<>(CEREMONY_TTL_MILLIS, MAX_PENDING, System::currentTimeMillis);

    public MfaService(
            RelyingParty relyingParty,
            UserRepository users,
            PasskeyCredentialRepository passkeys,
            RecoveryCodeRepository recoveryCodes) {
        this.relyingParty = relyingParty;
        this.users = users;
        this.passkeys = passkeys;
        this.recoveryCodes = recoveryCodes;
    }

    public boolean isEnabled(User user) {
        return passkeys.countByUser(user) > 0;
    }

    public List<PasskeyCredential> list(User user) {
        return passkeys.findByUserOrderByCreatedAtAsc(user);
    }

    public long remainingRecoveryCodes(User user) {
        return recoveryCodes.countByUserAndUsedAtIsNull(user);
    }

    // ----- sign-in with a second factor -----

    public String startLogin(User user) {
        return pendingLogins.put(new PendingLogin(user.getUsername()));
    }

    public String loginOptions(String mfaToken) {
        PendingLogin pending = pending(mfaToken);
        AssertionRequest request = relyingParty.startAssertion(StartAssertionOptions.builder()
                .username(pending.username)
                .userVerification(UserVerificationRequirement.PREFERRED)
                .build());
        pending.assertion = request;
        try {
            return request.toCredentialsGetJson();
        } catch (IOException ex) {
            throw new IllegalStateException("Could not build the passkey request", ex);
        }
    }

    @Transactional
    public User finishPasskeyLogin(String mfaToken, String credentialJson) {
        PendingLogin pending = pending(mfaToken);
        AssertionRequest request = pending.assertion;
        pending.assertion = null; // a challenge can be answered only once
        int left = consumeAttempt(mfaToken, pending);
        if (request == null) {
            throw failed(mfaToken, pending, left, "Start the passkey step first.");
        }
        try {
            PublicKeyCredential<AuthenticatorAssertionResponse, ClientAssertionExtensionOutputs> response =
                    PublicKeyCredential.parseAssertionResponseJson(credentialJson);
            AssertionResult result = relyingParty.finishAssertion(
                    FinishAssertionOptions.builder().request(request).response(response).build());
            if (!result.isSuccess()) {
                throw failed(mfaToken, pending, left, "Passkey verification failed.");
            }
            PasskeyCredential stored = passkeys
                    .findByCredentialId(result.getCredential().getCredentialId().getBase64Url())
                    .filter(p -> p.getUser().getUsername().equals(pending.username))
                    .orElseThrow(() -> failed(mfaToken, pending, left, "Passkey verification failed."));
            stored.setSignatureCount(result.getSignatureCount());
            stored.setLastUsedAt(Instant.now());
            passkeys.save(stored);
            pendingLogins.remove(mfaToken);
            return users.findByUsername(pending.username)
                    .orElseThrow(() -> failed(mfaToken, pending, left, "Passkey verification failed."));
        } catch (IOException | AssertionFailedException | IllegalArgumentException ex) {
            throw failed(mfaToken, pending, left, "Passkey verification failed.");
        }
    }

    @Transactional
    public User finishRecoveryLogin(String mfaToken, String rawCode) {
        PendingLogin pending = pending(mfaToken);
        int left = consumeAttempt(mfaToken, pending);
        User user = users.findByUsername(pending.username)
                .orElseThrow(() -> failed(mfaToken, pending, left, "Invalid recovery code."));
        RecoveryCode code = recoveryCodes
                .findByUserAndCodeHashAndUsedAtIsNull(user, TokenHasher.hash(normalize(rawCode)))
                .orElseThrow(() -> failed(mfaToken, pending, left, "Invalid recovery code."));
        if (recoveryCodes.markUsed(code.getId(), Instant.now()) != 1) {
            throw failed(mfaToken, pending, left, "Invalid recovery code.");
        }
        pendingLogins.remove(mfaToken);
        return user;
    }

    // ----- managing passkeys -----

    @Transactional
    public RegistrationStart startRegistration(User user) {
        if (user.getWebauthnUserHandle() == null) {
            byte[] handle = new byte[64];
            random.nextBytes(handle);
            user.setWebauthnUserHandle(Base64.getUrlEncoder().withoutPadding().encodeToString(handle));
            users.save(user);
        }
        UserIdentity identity = UserIdentity.builder()
                .name(user.getUsername())
                .displayName(user.getUsername())
                .id(PasskeyRegistry.decode(user.getWebauthnUserHandle()))
                .build();
        PublicKeyCredentialCreationOptions options = relyingParty.startRegistration(
                StartRegistrationOptions.builder()
                        .user(identity)
                        .authenticatorSelection(AuthenticatorSelectionCriteria.builder()
                                .residentKey(ResidentKeyRequirement.PREFERRED)
                                .userVerification(UserVerificationRequirement.PREFERRED)
                                .build())
                        .build());
        String ceremonyId = registrations.put(new RegistrationCeremony(user.getUsername(), options));
        try {
            return new RegistrationStart(ceremonyId, options.toCredentialsCreateJson());
        } catch (IOException ex) {
            throw new IllegalStateException("Could not build the passkey registration request", ex);
        }
    }

    @Transactional
    public FinishedRegistration finishRegistration(
            User user, String ceremonyId, String credentialJson, String nickname) {
        RegistrationCeremony ceremony = registrations.take(ceremonyId)
                .filter(c -> c.username().equals(user.getUsername()))
                .orElseThrow(() -> new MfaException("This request expired. Please try again."));
        try {
            PublicKeyCredential<AuthenticatorAttestationResponse, ClientRegistrationExtensionOutputs> response =
                    PublicKeyCredential.parseRegistrationResponseJson(credentialJson);
            RegistrationResult result = relyingParty.finishRegistration(
                    FinishRegistrationOptions.builder().request(ceremony.options()).response(response).build());

            String credentialId = result.getKeyId().getId().getBase64Url();
            if (passkeys.findByCredentialId(credentialId).isPresent()) {
                throw new MfaException("This passkey is already registered.");
            }
            boolean first = passkeys.countByUser(user) == 0;

            PasskeyCredential passkey = new PasskeyCredential();
            passkey.setUser(user);
            passkey.setCredentialId(credentialId);
            passkey.setPublicKeyCose(result.getPublicKeyCose().getBase64Url());
            passkey.setSignatureCount(result.getSignatureCount());
            passkey.setNickname(cleanNickname(nickname));
            passkey.setCreatedAt(Instant.now());
            passkeys.save(passkey);

            return new FinishedRegistration(passkey, first ? regenerateRecoveryCodes(user) : List.of());
        } catch (IOException | RegistrationFailedException | IllegalArgumentException ex) {
            throw new MfaException("Could not verify the new passkey.");
        }
    }

    @Transactional
    public void removePasskey(User user, Long passkeyId) {
        PasskeyCredential passkey = passkeys.findByIdAndUser(passkeyId, user)
                .orElseThrow(() -> new MfaException("Passkey not found."));
        passkeys.delete(passkey);
        if (passkeys.countByUser(user) == 0) {
            recoveryCodes.deleteByUser(user); // without passkeys the codes protect nothing
        }
    }

    /** Replaces all existing recovery codes and returns the new ones; they are never shown again. */
    @Transactional
    public List<String> regenerateRecoveryCodes(User user) {
        if (!isEnabled(user)) {
            throw new MfaException("Add a passkey first.");
        }
        recoveryCodes.deleteByUser(user);
        recoveryCodes.flush();
        List<String> plain = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
            String code = newRecoveryCode();
            RecoveryCode entity = new RecoveryCode();
            entity.setUser(user);
            entity.setCodeHash(TokenHasher.hash(code));
            recoveryCodes.save(entity);
            plain.add(format(code));
        }
        return plain;
    }

    /** Removes every passkey and recovery code, for example when a user lost all of them. */
    @Transactional
    public void resetAll(User user) {
        passkeys.deleteByUser(user);
        recoveryCodes.deleteByUser(user);
    }

    // ----- helpers -----

    private PendingLogin pending(String mfaToken) {
        return pendingLogins.peek(mfaToken)
                .orElseThrow(() -> new MfaException("Your sign-in expired. Please start again."));
    }

    private int consumeAttempt(String mfaToken, PendingLogin pending) {
        int left = pending.attemptsLeft.decrementAndGet();
        if (left < 0) {
            pendingLogins.remove(mfaToken);
            throw new MfaException("Too many attempts. Please sign in again.");
        }
        return left;
    }

    private MfaException failed(String mfaToken, PendingLogin pending, int attemptsLeft, String message) {
        if (attemptsLeft <= 0) {
            pendingLogins.remove(mfaToken);
        }
        return new MfaException(message, pending.username);
    }

    private String newRecoveryCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }

    private static String format(String code) {
        return code.substring(0, 4) + "-" + code.substring(4, 8) + "-" + code.substring(8, 12) + "-"
                + code.substring(12);
    }

    static String normalize(String rawCode) {
        return rawCode == null ? "" : rawCode.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    private static String cleanNickname(String nickname) {
        String trimmed = nickname == null ? "" : nickname.trim();
        if (trimmed.isEmpty()) {
            return "Passkey";
        }
        return trimmed.length() > 100 ? trimmed.substring(0, 100) : trimmed;
    }
}
