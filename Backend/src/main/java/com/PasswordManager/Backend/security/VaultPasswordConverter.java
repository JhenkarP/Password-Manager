package com.PasswordManager.Backend.security;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Encrypts the password column when saving a credential and decrypts it when loading. */
@Converter
public class VaultPasswordConverter implements AttributeConverter<String, String> {

    private final VaultCipher cipher;

    /** Receives the cipher used to encrypt and decrypt passwords. */
    public VaultPasswordConverter(VaultCipher cipher) {
        this.cipher = cipher;
    }

    /** Encrypts a password before it is written to the database. */
    @Override
    public String convertToDatabaseColumn(String password) {
        return password == null ? null : cipher.encrypt(password);
    }

    /** Decrypts a password read from the database. */
    @Override
    public String convertToEntityAttribute(String stored) {
        return stored == null ? null : cipher.decrypt(stored);
    }
}
