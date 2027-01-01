package gg.modl.backend.infrastructure.overload;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;

final class KeyedSlots<K> {
    private static final int PLACES_PER_SLOT = 2;

    private final ConcurrentHashMap<K, Queue> byKey = new ConcurrentHashMap<>();

    boolean acquire(K key, int slots, Duration patience) throws InterruptedException {
        Queue queue = join(key, slots);
        if (queue == null) {
            return false;
        }
        boolean acquired = false;
        try {
            acquired = queue.slots.tryAcquire(patience.toNanos(), TimeUnit.NANOSECONDS);
            return acquired;
        } finally {
            if (!acquired) {
                leave(key);
            }
        }
    }

    private @Nullable Queue join(K key, int slots) {
        AtomicBoolean joined = new AtomicBoolean();
        Queue queue = byKey.compute(key, (ignored, current) -> {
            Queue entered = current == null ? new Queue(slots) : current;
            joined.set(entered.members < slots * PLACES_PER_SLOT);
            return joined.get() ? entered.joined() : entered;
        });
        return joined.get() ? queue : null;
    }

    void release(K key) {
        Queue queue = byKey.get(key);
        if (queue != null) {
            queue.slots.release();
            leave(key);
        }
    }

    int trackedKeys() {
        return byKey.size();
    }

    private void leave(K key) {
        byKey.computeIfPresent(key, (ignored, current) -> current.left());
    }

    private static final class Queue {
        private final Semaphore slots;
        private int members;

        private Queue(int slots) {
            this.slots = new Semaphore(slots, true);
        }

        private Queue joined() {
            members++;
            return this;
        }

        private @Nullable Queue left() {
            members--;
            return members == 0 ? null : this;
        }
    }
}
