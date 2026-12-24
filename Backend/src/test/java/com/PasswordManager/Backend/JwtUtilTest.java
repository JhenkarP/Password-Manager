package com.PasswordManager.Backend;

import com.PasswordManager.Backend.util.JwtUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilTest {

    @Test
    void rejectsMissingShortAndRetiredSecrets() {
        assertThrows(IllegalStateException.class, () -> new JwtUtil(""));
        assertThrows(IllegalStateException.class, () -> new JwtUtil("too-short"));
        assertThrows(IllegalStateException.class,
                () -> new JwtUtil("super-secret-key-which-is-long-enough-to-be-secure"));
    }

    @Test
    void tokensAreOnlyValidForTheKeyThatSignedThem() {
        JwtUtil original = new JwtUtil("first-test-signing-key-0123456789abcdef");
        JwtUtil rotated = new JwtUtil("second-test-signing-key-0123456789abcde");
        String token = original.generateToken("owner", "ROLE_USER");

        assertTrue(original.validateToken(token));
        assertFalse(rotated.validateToken(token));
    }
}
