package com.PasswordManager.Backend.security;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** In-memory sliding-window limiter for sign-in and registration attempts. */
@Component
public class LoginRateLimiter {

    private static final int PRUNE_THRESHOLD = 10_000;

    private final int maxAttempts;
    private final long windowMillis;
    private final LongSupplier clock;
    private final Map<String, Deque<Long>> hits = new HashMap<>();

    @Autowired
    public LoginRateLimiter(
            @Value("${LOGIN_RATE_LIMIT_ATTEMPTS:20}") int maxAttempts,
            @Value("${LOGIN_RATE_LIMIT_WINDOW_SECONDS:300}") long windowSeconds) {
        this(maxAttempts, windowSeconds * 1000, System::currentTimeMillis);
    }

    public LoginRateLimiter(int maxAttempts, long windowMillis, LongSupplier clock) {
        this.maxAttempts = maxAttempts;
        this.windowMillis = windowMillis;
        this.clock = clock;
    }

    public synchronized boolean tryAcquire(String key) {
        long now = clock.getAsLong();
        if (hits.size() > PRUNE_THRESHOLD) {
            hits.values().removeIf(window -> window.isEmpty() || window.peekLast() <= now - windowMillis);
        }

        Deque<Long> window = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        while (!window.isEmpty() && window.peekFirst() <= now - windowMillis) {
            window.pollFirst();
        }
        if (window.size() >= maxAttempts) {
            return false;
        }
        window.addLast(now);
        return true;
    }

    public synchronized long secondsUntilAvailable(String key) {
        Deque<Long> window = hits.get(key);
        if (window == null || window.isEmpty()) {
            return 0;
        }
        long waitMillis = window.peekFirst() + windowMillis - clock.getAsLong();
        return Math.max(1, (waitMillis + 999) / 1000);
    }
}
