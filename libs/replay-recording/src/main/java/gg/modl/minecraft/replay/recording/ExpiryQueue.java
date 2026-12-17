package gg.modl.minecraft.replay.recording;

import java.util.PriorityQueue;

final class ExpiryQueue {
    private final PriorityQueue<Entry> entries = new PriorityQueue<>((left, right) -> Long.compare(left.time, right.time));

    void add(long key, long time) {
        entries.add(new Entry(key, time));
    }

    void expireBefore(long time, Expired action) {
        Entry head = entries.peek();
        while (head != null && head.time < time) {
            entries.poll();
            action.accept(head.key, head.time);
            head = entries.peek();
        }
    }

    int size() {
        return entries.size();
    }

    void clear() {
        entries.clear();
    }

    interface Expired {
        void accept(long key, long time);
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
