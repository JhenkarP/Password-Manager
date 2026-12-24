package com.PasswordManager.Backend.security;

import java.util.function.LongSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.repository.UserRepository;

/** Temporarily locks an account after repeated failed sign-ins. */
@Service
public class LoginAttemptService {

    public static final int MAX_FAILURES = 5;
    public static final long LOCK_MILLIS = 15 * 60 * 1000L;

    private final UserRepository users;
    private final LongSupplier clock;

    @Autowired
    public LoginAttemptService(UserRepository users) {
        this(users, System::currentTimeMillis);
    }

    public LoginAttemptService(UserRepository users, LongSupplier clock) {
        this.users = users;
        this.clock = clock;
    }

    public boolean isLocked(User user) {
        Long lockedUntil = user.getLockedUntil();
        return lockedUntil != null && lockedUntil > clock.getAsLong();
    }

    public void recordFailure(User user) {
        if (isLocked(user)) {
            return;
        }
        int failures = user.getFailedLoginAttempts() + 1;
        if (failures >= MAX_FAILURES) {
            user.setLockedUntil(clock.getAsLong() + LOCK_MILLIS);
            failures = 0;
        }
        user.setFailedLoginAttempts(failures);
        users.save(user);
    }

    /** Clears the counters on the entity; the caller saves it together with the new session. */
    public void resetFailures(User user) {
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
    }
}
