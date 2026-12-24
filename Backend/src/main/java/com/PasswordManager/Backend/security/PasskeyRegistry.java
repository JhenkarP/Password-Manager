package com.PasswordManager.Backend.security;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.PasswordManager.Backend.model.PasskeyCredential;
import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.repository.PasskeyCredentialRepository;
import com.PasswordManager.Backend.repository.UserRepository;
import com.yubico.webauthn.CredentialRepository;
import com.yubico.webauthn.RegisteredCredential;
import com.yubico.webauthn.data.ByteArray;
import com.yubico.webauthn.data.PublicKeyCredentialDescriptor;
import com.yubico.webauthn.data.exception.Base64UrlException;

/** Lets the WebAuthn library look up a user's registered passkeys in our database. */
@Component
public class PasskeyRegistry implements CredentialRepository {

    private final UserRepository users;
    private final PasskeyCredentialRepository passkeys;

    public PasskeyRegistry(UserRepository users, PasskeyCredentialRepository passkeys) {
        this.users = users;
        this.passkeys = passkeys;
    }

    static ByteArray decode(String base64Url) {
        try {
            return ByteArray.fromBase64Url(base64Url);
        } catch (Base64UrlException ex) {
            throw new IllegalStateException("Stored passkey data is not valid base64url", ex);
        }
    }

    @Override
    public Set<PublicKeyCredentialDescriptor> getCredentialIdsForUsername(String username) {
        return users.findByUsername(username)
                .map(user -> passkeys.findByUserOrderByCreatedAtAsc(user).stream()
                        .map(p -> PublicKeyCredentialDescriptor.builder().id(decode(p.getCredentialId())).build())
                        .collect(Collectors.toCollection(LinkedHashSet::new)))
                .orElseGet(LinkedHashSet::new);
    }

    @Override
    public Optional<ByteArray> getUserHandleForUsername(String username) {
        return users.findByUsername(username)
                .map(User::getWebauthnUserHandle)
                .filter(Objects::nonNull)
                .map(PasskeyRegistry::decode);
    }

    @Override
    public Optional<String> getUsernameForUserHandle(ByteArray userHandle) {
        return users.findByWebauthnUserHandle(userHandle.getBase64Url()).map(User::getUsername);
    }

    @Override
    public Optional<RegisteredCredential> lookup(ByteArray credentialId, ByteArray userHandle) {
        return passkeys.findByCredentialId(credentialId.getBase64Url())
                .filter(p -> userHandle.getBase64Url().equals(p.getUser().getWebauthnUserHandle()))
                .map(PasskeyRegistry::toRegistered);
    }

    @Override
    public Set<RegisteredCredential> lookupAll(ByteArray credentialId) {
        return passkeys.findAllByCredentialId(credentialId.getBase64Url()).stream()
                .map(PasskeyRegistry::toRegistered)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static RegisteredCredential toRegistered(PasskeyCredential p) {
        return RegisteredCredential.builder()
                .credentialId(decode(p.getCredentialId()))
                .userHandle(decode(p.getUser().getWebauthnUserHandle()))
                .publicKeyCose(decode(p.getPublicKeyCose()))
                .signatureCount(p.getSignatureCount())
                .build();
    }
}
