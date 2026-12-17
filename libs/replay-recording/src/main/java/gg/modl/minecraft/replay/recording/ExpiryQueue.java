package gg.modl.minecraft.replay.recording;

import java.util.HashSet;
import java.util.PriorityQueue;
import java.util.Set;

final class ExpiryQueue {
    static final long NOT_EXPIRING = Long.MIN_VALUE;

    private final PriorityQueue<Entry> entries = new PriorityQueue<>((left, right) -> Long.compare(left.time, right.time));
    private final Set<Long> pending = new HashSet<>();

    void add(long key, long time) {
        if (pending.add(key)) entries.add(new Entry(key, time));
    }

    void expireBefore(long time, Expiring expiring) {
        Entry head = entries.peek();
        while (head != null && head.time < time) {
            entries.poll();
            long current = expiring.expiresAt(head.key);
            if (current == NOT_EXPIRING) {
                pending.remove(head.key);
            } else if (current < time) {
                pending.remove(head.key);
                expiring.expire(head.key);
            } else {
                entries.add(new Entry(head.key, current));
            }
            head = entries.peek();
        }
    }

    int size() {
        return entries.size();
    }

    void clear() {
        entries.clear();
        pending.clear();
    }

    interface Expiring {
        long expiresAt(long key);

        void expire(long key);
    }

    private static final class Entry {
        private final long key;
        private final long time;

        private Entry(long key, long time) {
            this.key = key;
            this.time = time;
        }
    }
}
