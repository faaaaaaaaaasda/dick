package net.negativesmp.core;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Per-player, per-key cooldowns. Survives relogs for as long as the server stays up. */
public final class CooldownTracker {
    private final Map<UUID, Map<String, Long>> expiry = new HashMap<>();
    private final LongSupplier clock;

    public CooldownTracker(LongSupplier clock) { this.clock = clock; }

    public synchronized long remainingMs(UUID id, String key) {
        Map<String, Long> m = expiry.get(id);
        if (m == null) return 0;
        Long e = m.get(key);
        if (e == null) return 0;
        long r = e - clock.getAsLong();
        if (r <= 0) { m.remove(key); return 0; }
        return r;
    }

    public synchronized boolean ready(UUID id, String key) { return remainingMs(id, key) == 0; }

    public synchronized void start(UUID id, String key, long durationMs) {
        expiry.computeIfAbsent(id, k -> new HashMap<>()).put(key, clock.getAsLong() + durationMs);
    }

    /** Atomically checks and starts the cooldown. Returns false (and changes nothing) if still cooling down. */
    public synchronized boolean tryUse(UUID id, String key, long durationMs) {
        if (!ready(id, key)) return false;
        start(id, key, durationMs);
        return true;
    }

    public synchronized void clear(UUID id) { expiry.remove(id); }
}
