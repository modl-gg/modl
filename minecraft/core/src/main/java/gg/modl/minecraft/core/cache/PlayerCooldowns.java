package gg.modl.minecraft.core.cache;

import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

public final class PlayerCooldowns {
    static final int MAX_ENTRIES = 10_000;

    private final LongSupplier clock;
    private final int capacity;
    private final Map<Key, Use> usesOldestFirst = new LinkedHashMap<>();

    public PlayerCooldowns(LongSupplier clock) {
        this(clock, MAX_ENTRIES);
    }

    PlayerCooldowns(LongSupplier clock, int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity must be positive");
        this.clock = clock;
        this.capacity = capacity;
    }

    public synchronized long remainingMs(UUID player, String key, long durationMs) {
        Use lastUse = usesOldestFirst.get(new Key(player, key));
        return lastUse == null ? 0 : lastUse.remainingMs(clock.getAsLong(), durationMs);
    }

    public synchronized @Nullable CooldownReservation tryAcquire(UUID player, String key, long durationMs) {
        if (remainingMs(player, key, durationMs) > 0) return null;
        long now = clock.getAsLong();
        Key used = new Key(player, key);
        usesOldestFirst.remove(used);
        makeRoom(now);
        Use use = new Use(now, durationMs);
        usesOldestFirst.put(used, use);
        return new CooldownReservation(() -> release(used, use));
    }

    private synchronized void release(Key used, Use use) {
        usesOldestFirst.remove(used, use);
    }

    private void makeRoom(long now) {
        if (usesOldestFirst.size() < capacity) return;
        usesOldestFirst.values().removeIf(use -> use.hasEnded(now));
        if (usesOldestFirst.size() < capacity) return;
        Iterator<Key> oldest = usesOldestFirst.keySet().iterator();
        oldest.next();
        oldest.remove();
    }

    @Value
    private static class Key {
        UUID player;
        String key;
    }

    private static final class Use {
        private final long at;
        private final long acquiredForMs;

        private Use(long at, long acquiredForMs) {
            this.at = at;
            this.acquiredForMs = acquiredForMs;
        }

        private long remainingMs(long now, long durationMs) {
            return Math.max(0, durationMs - (now - at));
        }

        private boolean hasEnded(long now) {
            return remainingMs(now, acquiredForMs) == 0;
        }
    }
}
