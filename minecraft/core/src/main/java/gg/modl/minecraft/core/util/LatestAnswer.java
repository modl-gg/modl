package gg.modl.minecraft.core.util;

public final class LatestAnswer {
    private long lastBegun;
    private long lastApplied;

    public synchronized long begin() {
        return ++lastBegun;
    }

    public synchronized boolean applyIfNewest(long ticket, Runnable action) {
        if (ticket <= lastApplied) return false;
        lastApplied = ticket;
        action.run();
        return true;
    }
}
