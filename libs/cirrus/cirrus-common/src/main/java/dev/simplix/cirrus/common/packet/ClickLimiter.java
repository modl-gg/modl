package dev.simplix.cirrus.common.packet;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

final class ClickLimiter {

    static final int CLICKS_PER_WINDOW = 20;
    static final long WINDOW_MS = 1_000;

    private final LongSupplier clock;
    private final Map<UUID, Window> windowsOldestFirst = new LinkedHashMap<>();

    ClickLimiter(LongSupplier clock) {
        this.clock = clock;
    }

    synchronized boolean allows(UUID player) {
        long now = clock.getAsLong();
        Iterator<Window> oldest = windowsOldestFirst.values().iterator();
        while (oldest.hasNext() && now - oldest.next().startedAt >= WINDOW_MS) {
            oldest.remove();
        }
        Window window = windowsOldestFirst.computeIfAbsent(player, ignored -> new Window(now));
        window.clicks++;
        return window.clicks <= CLICKS_PER_WINDOW;
    }

    private static final class Window {

        private final long startedAt;
        private int clicks;

        private Window(long startedAt) {
            this.startedAt = startedAt;
        }
    }
}
