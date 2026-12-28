package gg.modl.minecraft.core.voice.capture;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

public final class VoiceCaptureLimiter {
    public static final int CAPTURES_PER_HOUR = 5;
    static final long WINDOW_MILLIS = 60L * 60_000L;
    static final int MAX_REPORTERS = 10_000;

    private final LongSupplier clock;
    private final Map<UUID, Deque<Long>> recent = new LinkedHashMap<>();

    public VoiceCaptureLimiter(LongSupplier clock) {
        this.clock = clock;
    }

    public synchronized boolean available(UUID reporter) {
        Deque<Long> captures = recent.get(reporter);
        if (captures == null) return true;
        long now = clock.getAsLong();
        int inWindow = 0;
        for (long at : captures) {
            if (now - at < WINDOW_MILLIS) inWindow++;
        }
        return inWindow < CAPTURES_PER_HOUR;
    }

    public synchronized boolean tryAcquire(UUID reporter) {
        long now = clock.getAsLong();
        Deque<Long> captures = recent.remove(reporter);
        if (captures == null) captures = new ArrayDeque<>();
        while (!captures.isEmpty() && now - captures.peekFirst() >= WINDOW_MILLIS) captures.removeFirst();
        boolean allowed = captures.size() < CAPTURES_PER_HOUR;
        if (allowed) captures.addLast(now);
        if (!captures.isEmpty()) recent.put(reporter, captures);
        trim();
        return allowed;
    }

    public synchronized void giveBack(UUID reporter) {
        Deque<Long> captures = recent.get(reporter);
        if (captures == null) return;
        captures.pollLast();
        if (captures.isEmpty()) recent.remove(reporter);
    }

    private void trim() {
        Iterator<Deque<Long>> oldest = recent.values().iterator();
        while (recent.size() > MAX_REPORTERS && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }
}
