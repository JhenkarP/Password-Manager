package com.PasswordManager.Backend.security;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** Short-lived, single-use server-side state keyed by an unguessable random id. */
public final class ExpiringStore<V> {

    /** A stored value together with the time it expires. */
    private record Entry<V>(V value, long expiresAt) {
    }

    private final Map<String, Entry<V>> entries = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final long ttlMillis;
    private final int maxEntries;
    private final LongSupplier clock;

    /** Creates a store whose entries expire after the given time and that holds at most maxEntries. */
    public ExpiringStore(long ttlMillis, int maxEntries, LongSupplier clock) {
        this.ttlMillis = ttlMillis;
        this.maxEntries = maxEntries;
        this.clock = clock;
    }

    /** Stores a value and returns the random id that retrieves it. */
    public String put(V value) {
        makeRoom();
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String id = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        entries.put(id, new Entry<>(value, clock.getAsLong() + ttlMillis));
        return id;
    }

    /** Returns the value without removing it, unless the id is unknown or has expired. */
    public Optional<V> peek(String id) {
        Entry<V> entry = id == null ? null : entries.get(id);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.expiresAt() <= clock.getAsLong()) {
            entries.remove(id);
            return Optional.empty();
        }
        return Optional.of(entry.value());
    }

    /** Returns the value and removes it, so each ceremony can be completed only once. */
    public Optional<V> take(String id) {
        Optional<V> value = peek(id);
        value.ifPresent(v -> entries.remove(id));
        return value;
    }

    /** Discards the value for an id, if present. */
    public void remove(String id) {
        if (id != null) {
            entries.remove(id);
        }
    }

    /** Frees space when the store is full by dropping expired entries, then the oldest one if needed. */
    private void makeRoom() {
        if (entries.size() < maxEntries) {
            return;
        }
        long now = clock.getAsLong();
        entries.values().removeIf(entry -> entry.expiresAt() <= now);
        if (entries.size() >= maxEntries) {
            entries.entrySet().stream()
                    .min((a, b) -> Long.compare(a.getValue().expiresAt(), b.getValue().expiresAt()))
                    .ifPresent(oldest -> entries.remove(oldest.getKey()));
        }
    }
}
