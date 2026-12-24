package com.PasswordManager.Backend;

import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.repository.UserRepository;
import com.PasswordManager.Backend.security.AdminBootstrap;
import com.PasswordManager.Backend.security.MfaService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminBootstrapTest {

    private static final String NEW_PASSWORD = "a-new-long-password";

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final UserRepository users = mock(UserRepository.class);
    private final MfaService mfa = mock(MfaService.class);

    private AdminBootstrap bootstrap(String username, String password, boolean reset) {
        return new AdminBootstrap(users, encoder, mfa, username, password, reset);
    }

    private User user(String name, String role, String rawPassword) {
        User user = new User();
        user.setUsername(name);
        user.setRole(role);
        user.setPassword(encoder.encode(rawPassword));
        return user;
    }

    @Test
    void createsConfiguredAdministratorWhenMissing() {
        when(users.findByUsername("owner")).thenReturn(Optional.empty());

        bootstrap("owner", NEW_PASSWORD, false).run();

        verify(users).save(argThat(saved -> "ROLE_ADMIN".equals(saved.getRole())
                && "owner".equals(saved.getUsername())
                && encoder.matches(NEW_PASSWORD, saved.getPassword())));
    }

    @Test
    void leavesExistingAdministratorUnchangedUnlessResetIsRequested() {
        User admin = user("owner", "ROLE_ADMIN", "original-password");
        when(users.findByUsername("owner")).thenReturn(Optional.of(admin));
        when(users.findByRole("ROLE_ADMIN")).thenReturn(List.of(admin));

        bootstrap("owner", NEW_PASSWORD, false).run();

        verify(users, never()).save(any());
        assertTrue(encoder.matches("original-password", admin.getPassword()));
    }

    @Test
    void resetChangesPasswordAndInvalidatesSessions() {
        User admin = user("owner", "ROLE_ADMIN", "forgotten-password");
        admin.setRefreshToken("old-refresh-token");
        admin.setTokenIssuedAt(1L);
        when(users.findByUsername("owner")).thenReturn(Optional.of(admin));
        when(users.findByRole("ROLE_ADMIN")).thenReturn(List.of(admin));

        bootstrap("owner", NEW_PASSWORD, true).run();

        assertTrue(encoder.matches(NEW_PASSWORD, admin.getPassword()));
        assertNull(admin.getRefreshToken());
        assertTrue(admin.getTokenIssuedAt() > 1L);
        verify(users).save(admin);
        verify(mfa).resetAll(admin);
    }

    @Test
    void refusesWeakPasswordsAndRegularAccounts() {
        assertThrows(IllegalStateException.class, () -> bootstrap("owner", "short", false).run());
        assertThrows(IllegalStateException.class, () -> bootstrap("owner", "admin123", false).run());
        assertThrows(IllegalStateException.class, () -> bootstrap("", "", true).run());

        when(users.findByUsername("member")).thenReturn(Optional.of(user("member", "ROLE_USER", "member-password")));
        assertThrows(IllegalStateException.class, () -> bootstrap("member", NEW_PASSWORD, true).run());
        verify(users, never()).save(any());
    }

    @Test
    void refusesToStartWhileAnAdministratorKeepsTheRetiredDefault() {
        User legacy = user("admin", "ROLE_ADMIN", "admin123");
        when(users.findByRole("ROLE_ADMIN")).thenReturn(List.of(legacy));
        when(users.findByUsername("admin")).thenReturn(Optional.of(legacy));

        assertThrows(IllegalStateException.class, () -> bootstrap("", "", false).run());

        bootstrap("admin", NEW_PASSWORD, true).run();
        assertFalse(encoder.matches("admin123", legacy.getPassword()));
        assertDoesNotThrow(() -> bootstrap("", "", false).run());
    }

    @Test
    void userJsonHidesSecretsAndIgnoresClientControlledIdentity() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        User stored = user("owner", "ROLE_USER", "hash-source");
        stored.setId(7L);
        stored.setRefreshToken("refresh-token-value");
        stored.setTokenIssuedAt(123L);

        String json = mapper.writeValueAsString(stored);
        assertFalse(json.contains("password"));
        assertFalse(json.contains("refresh"));
        assertFalse(json.contains("tokenIssuedAt"));
        assertTrue(json.contains("\"id\":7"));

        User submitted = mapper.readValue(
                "{\"id\":1,\"username\":\"new\",\"password\":\"secret-value\",\"refreshToken\":\"x\",\"credentials\":[{}]}",
                User.class);
        assertNull(submitted.getId());
        assertEquals("secret-value", submitted.getPassword());
        assertNull(submitted.getRefreshToken());
        assertTrue(submitted.getCredentials().isEmpty());
    }
}
