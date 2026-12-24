package com.PasswordManager.Backend.security;

import java.sql.Connection;
import java.sql.SQLException;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.stereotype.Component;

/** One-time migration that encrypts the plaintext passwords an older version stored. */
@Component
public class V1__Encrypt_vault_passwords extends BaseJavaMigration {

    private final VaultCipher cipher;

    /** Receives the cipher used to encrypt each password. */
    public V1__Encrypt_vault_passwords(VaultCipher cipher) {
        this.cipher = cipher;
    }

    /** Widens the password column and encrypts every existing password in place. */
    @Override
    public void migrate(Context context) throws SQLException {
        Connection connection = context.getConnection();
        try (var tables = connection.getMetaData().getTables(
                connection.getCatalog(), connection.getSchema(), "credential", new String[]{"TABLE"})) {
            if (!tables.next()) {
                return; // On a fresh install, Hibernate creates the encrypted column after Flyway runs.
            }
        }

        try (var ddl = connection.createStatement()) {
            ddl.executeUpdate("ALTER TABLE credential ALTER COLUMN password TYPE text");
        }

        try (var read = connection.prepareStatement("SELECT id, password FROM credential WHERE password IS NOT NULL");
             var write = connection.prepareStatement("UPDATE credential SET password = ? WHERE id = ?")) {
            read.setFetchSize(100);
            try (var rows = read.executeQuery()) {
                while (rows.next()) {
                    write.setString(1, cipher.encrypt(rows.getString("password")));
                    write.setLong(2, rows.getLong("id"));
                    write.executeUpdate();
                }
            }
        }
    }
}
