package gg.modl.minecraft.spigot.features;

import java.util.function.LongSupplier;

final class ChunkRefreshBudget {
    static final long WINDOW_NANOS = 50_000_000L;

    private final int perWindow;
    private final LongSupplier nanoClock;
    private long windowStart;
    private int usedInWindow;

    ChunkRefreshBudget(int perWindow, LongSupplier nanoClock) {
        this.perWindow = perWindow;
        this.nanoClock = nanoClock;
        this.windowStart = nanoClock.getAsLong();
    }

    synchronized int allowance(int wanted) {
        long now = nanoClock.getAsLong();
        if (now - windowStart >= WINDOW_NANOS) {
            windowStart = now;
            usedInWindow = 0;
        }
        int granted = Math.max(0, Math.min(wanted, perWindow - usedInWindow));
        usedInWindow += granted;
        return granted;
    }
}
