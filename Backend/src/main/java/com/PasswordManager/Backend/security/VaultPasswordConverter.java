package com.PasswordManager.Backend.security;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class VaultPasswordConverter implements AttributeConverter<String, String> {

    private final VaultCipher cipher;

    public VaultPasswordConverter(VaultCipher cipher) {
        this.cipher = cipher;
    }

    @Override
    public String convertToDatabaseColumn(String password) {
        return password == null ? null : cipher.encrypt(password);
    }

    @Override
    public String convertToEntityAttribute(String stored) {
        return stored == null ? null : cipher.decrypt(stored);
    }
}
