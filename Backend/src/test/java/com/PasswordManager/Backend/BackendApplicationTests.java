package com.PasswordManager.Backend;

import com.PasswordManager.Backend.model.Credential;
import com.PasswordManager.Backend.repository.CredentialRepository;
import com.PasswordManager.Backend.security.V1__Encrypt_vault_passwords;
import com.PasswordManager.Backend.security.VaultCipher;
import java.util.Base64;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class BackendApplicationTests {

    @Autowired
    private CredentialRepository credentials;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private VaultCipher cipher;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry props) {
        props.add("VAULT_ENCRYPTION_KEY", () -> Base64.getEncoder().encodeToString(new byte[32]));
        props.add("JWT_SECRET", () -> "test-only-signing-key-0123456789abcdef");
        if (!Boolean.getBoolean("vault.test.postgres")) {
            props.add("spring.datasource.url",
                    () -> "jdbc:h2:mem:vault;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
            props.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
            props.add("spring.datasource.username", () -> "sa");
            props.add("spring.datasource.password", () -> "");
            props.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.H2Dialect");
        }
    }

    @Test
    void encryptsNewAndUpdatedPasswordsAndDecryptsOnRead() {
        Credential credential = new Credential();
        String password = "pässword!".repeat(20);
        credential.setPassword(password);
        credentials.saveAndFlush(credential);

        String beforeUpdate = jdbc.queryForObject(
                "SELECT password FROM credential WHERE id = ?", String.class, credential.getId());
        assertNotEquals(password, beforeUpdate);
        assertEquals(password, credentials.findById(credential.getId()).orElseThrow().getPassword());

        credential.setPassword("new-test-password");
        credentials.saveAndFlush(credential);
        String afterUpdate = jdbc.queryForObject(
                "SELECT password FROM credential WHERE id = ?", String.class, credential.getId());
        assertNotEquals(credential.getPassword(), afterUpdate);
        assertEquals(credential.getPassword(), credentials.findById(credential.getId()).orElseThrow().getPassword());
    }

    @Test
    void migratesEveryLegacyPasswordOnceIncludingPrefixLikeValues() {
        String schema = "legacy_vault_" + UUID.randomUUID().toString().replace("-", "");
        String table = schema + ".credential";
        jdbc.execute("CREATE SCHEMA " + schema);
        try {
            jdbc.execute("CREATE TABLE " + table + " (id BIGINT PRIMARY KEY, password VARCHAR(255))");
            String longPassword = "x".repeat(255);
            jdbc.update("INSERT INTO " + table + " VALUES (1, ?), (2, ?), (3, NULL)",
                    longPassword, "v1:original-password");

            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .defaultSchema(schema)
                    .baselineOnMigrate(true)
                    .baselineVersion("0")
                    .javaMigrations(new V1__Encrypt_vault_passwords(cipher))
                    .load();

            assertEquals(1, flyway.migrate().migrationsExecuted);
            String first = legacyPassword(table, 1);
            String second = legacyPassword(table, 2);
            assertTrue(first.length() > 255);
            assertEquals(longPassword, cipher.decrypt(first));
            assertEquals("v1:original-password", cipher.decrypt(second));
            assertNull(legacyPassword(table, 3));

            assertEquals(0, flyway.migrate().migrationsExecuted);
            assertEquals(first, legacyPassword(table, 1));
            assertEquals(second, legacyPassword(table, 2));
        } finally {
            jdbc.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    @Test
    void encryptsIdenticalPasswordsDifferentlyAndRejectsTamperedCiphertext() {
        String stored = cipher.encrypt("test-password");
        assertNotEquals(stored, cipher.encrypt("test-password"));
        byte[] envelope = Base64.getDecoder().decode(stored.substring("v1:".length()));
        envelope[envelope.length - 1] ^= 1;
        String tampered = "v1:" + Base64.getEncoder().encodeToString(envelope);

        assertThrows(IllegalStateException.class, () -> cipher.decrypt(tampered));
        assertThrows(IllegalArgumentException.class, () -> new VaultCipher(""));
    }

    private String legacyPassword(String table, long id) {
        return jdbc.queryForObject(
                "SELECT password FROM " + table + " WHERE id = ?", String.class, id);
    }
}
