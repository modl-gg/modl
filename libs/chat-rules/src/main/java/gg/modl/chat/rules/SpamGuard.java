package gg.modl.chat.rules;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class SpamGuard {
    public static final int DEFAULT_CAPACITY = 10_000;

    private final Map<UUID, SpeakerHistory> histories;

    public SpamGuard() {
        this(DEFAULT_CAPACITY);
    }

    public SpamGuard(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("A spam guard holds at least one speaker");
        }
        this.histories = new BoundedHistories(capacity);
    }

    public SpeakerHistory historyOf(UUID speaker) {
        synchronized (histories) {
            SpeakerHistory history = histories.get(speaker);
            if (history == null) {
                history = new SpeakerHistory();
                histories.put(speaker, history);
            }
            return history;
        }
    }

    public void forget(UUID speaker) {
        synchronized (histories) {
            histories.remove(speaker);
        }
    }

    public int size() {
        synchronized (histories) {
            return histories.size();
        }
    }

    private static final class BoundedHistories extends LinkedHashMap<UUID, SpeakerHistory> {
        private static final long serialVersionUID = 1L;
        private static final float LOAD_FACTOR = 0.75f;
        private static final int INITIAL_CAPACITY = 16;

        private final int capacity;

        BoundedHistories(int capacity) {
            super(INITIAL_CAPACITY, LOAD_FACTOR, true);
            this.capacity = capacity;
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, SpeakerHistory> eldest) {
            return size() > capacity;
        }
    }
}
