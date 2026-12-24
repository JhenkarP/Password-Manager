package com.PasswordManager.Backend.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Encrypts and decrypts saved vault passwords with AES-256-GCM using the key from VAULT_ENCRYPTION_KEY. */
@Component
public class VaultCipher {

    private static final String PREFIX = "v1:";
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    /** Loads the encryption key and refuses to start unless it is exactly 32 bytes of Base64. */
    public VaultCipher(@Value("${VAULT_ENCRYPTION_KEY:}") String encodedKey) {
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(encodedKey);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("VAULT_ENCRYPTION_KEY must contain 32 Base64-encoded bytes");
        }
        if (decoded.length != 32) {
            throw new IllegalArgumentException("VAULT_ENCRYPTION_KEY must contain 32 Base64-encoded bytes");
        }
        key = new SecretKeySpec(decoded, "AES");
    }

    /** Encrypts a password with a fresh random nonce and returns it as a versioned text value. */
    public String encrypt(String password) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);

        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, nonce)
                    .doFinal(password.getBytes(StandardCharsets.UTF_8));
            byte[] envelope = ByteBuffer.allocate(nonce.length + encrypted.length)
                    .put(nonce).put(encrypted).array();
            return PREFIX + Base64.getEncoder().encodeToString(envelope);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Could not encrypt the vault password", ex);
        }
    }

    /** Decrypts a stored value. Fails if the value was changed or encrypted with a different key. */
    public String decrypt(String stored) {
        if (!stored.startsWith(PREFIX)) {
            throw new IllegalStateException("Unrecognized vault password format");
        }

        try {
            ByteBuffer envelope = ByteBuffer.wrap(Base64.getDecoder().decode(stored.substring(PREFIX.length())));
            if (envelope.remaining() < NONCE_BYTES + TAG_BITS / Byte.SIZE) {
                throw new IllegalArgumentException("Incomplete vault password");
            }
            byte[] nonce = new byte[NONCE_BYTES];
            byte[] encrypted = new byte[envelope.remaining() - NONCE_BYTES];
            envelope.get(nonce).get(encrypted);
            return new String(cipher(Cipher.DECRYPT_MODE, nonce).doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException | GeneralSecurityException ex) {
            throw new IllegalStateException("Could not authenticate the encrypted vault password");
        }
    }

    /** Creates a ready-to-use AES-GCM cipher for the given mode and nonce. */
    private Cipher cipher(int mode, byte[] nonce) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        return cipher;
    }
}
