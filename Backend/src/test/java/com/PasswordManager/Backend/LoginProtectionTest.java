package com.PasswordManager.Backend;

import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.repository.UserRepository;
import com.PasswordManager.Backend.security.LoginAttemptService;
import com.PasswordManager.Backend.security.LoginRateLimiter;
import com.PasswordManager.Backend.util.PasswordPolicy;
import com.PasswordManager.Backend.util.TokenHasher;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LoginProtectionTest {

    private final AtomicLong now = new AtomicLong(1_000_000L);

    @Test
    void locksAfterFiveFailuresWithoutExtendingAnActiveLock() {
        UserRepository users = mock(UserRepository.class);
        LoginAttemptService attempts = new LoginAttemptService(users, now::get);
        User user = new User();

        for (int i = 0; i < LoginAttemptService.MAX_FAILURES - 1; i++) {
            attempts.recordFailure(user);
            assertFalse(attempts.isLocked(user));
        }
        attempts.recordFailure(user);
        assertTrue(attempts.isLocked(user));

        long lockedUntil = user.getLockedUntil();
        now.addAndGet(60_000);
        attempts.recordFailure(user);
        assertEquals(lockedUntil, user.getLockedUntil());

        now.set(lockedUntil + 1);
        assertFalse(attempts.isLocked(user));
    }

    @Test
    void successfulSignInClearsFailures() {
        LoginAttemptService attempts = new LoginAttemptService(mock(UserRepository.class), now::get);
        User user = new User();
        attempts.recordFailure(user);
        attempts.recordFailure(user);

        attempts.resetFailures(user);

        assertEquals(0, user.getFailedLoginAttempts());
        assertNull(user.getLockedUntil());
    }

    @Test
    void rateLimiterBlocksPerKeyAndRecoversAfterTheWindow() {
        LoginRateLimiter limiter = new LoginRateLimiter(3, 10_000, now::get);

        assertTrue(limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("a"));
        assertFalse(limiter.tryAcquire("a"));
        assertTrue(limiter.secondsUntilAvailable("a") >= 1);
        assertTrue(limiter.tryAcquire("b"));

        now.addAndGet(10_001);
        assertTrue(limiter.tryAcquire("a"));
    }

    @Test
    void passwordPolicyRejectsShortPredictableAndUsernamePasswords() {
        assertTrue(PasswordPolicy.violation("Sh0rt!", "owner").isPresent());
        assertTrue(PasswordPolicy.violation("password1234", "owner").isPresent());
        assertTrue(PasswordPolicy.violation("my-OWNER-account-pass-77", "owner").isPresent());
        assertTrue(PasswordPolicy.violation("x".repeat(129), "owner").isPresent());
        assertTrue(PasswordPolicy.violation("q7#Lm9vXz!2pRt8K", "owner").isEmpty());
        assertTrue(PasswordPolicy.violation(null, "owner").isPresent());
    }

    @Test
    void refreshTokensAreStoredAsMatchingHashesOnly() {
        String hash = TokenHasher.hash("refresh-token-value");

        assertNotEquals("refresh-token-value", hash);
        assertTrue(TokenHasher.matches("refresh-token-value", hash));
        assertFalse(TokenHasher.matches("another-token", hash));
        assertFalse(TokenHasher.matches("refresh-token-value", "refresh-token-value"));
        assertFalse(TokenHasher.matches("refresh-token-value", null));
    }
}
