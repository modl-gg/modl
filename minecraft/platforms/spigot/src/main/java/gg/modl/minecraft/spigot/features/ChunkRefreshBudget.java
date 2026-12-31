package gg.modl.minecraft.spigot.features;

import java.util.function.LongSupplier;

final class ChunkRefreshBudget {
    static final long TICK_NANOS = 50_000_000L;

    private final int perTick;
    private final LongSupplier nanoClock;
    private long renewedAt;
    private double left;

    ChunkRefreshBudget(int perTick, LongSupplier nanoClock) {
        this.perTick = perTick;
        this.nanoClock = nanoClock;
        this.renewedAt = nanoClock.getAsLong();
        this.left = perTick;
    }

    synchronized boolean open() {
        renew();
        return left >= 1;
    }

    synchronized void spend(int cost) {
        renew();
        left -= cost;
    }

    private void renew() {
        long now = nanoClock.getAsLong();
        left = Math.min(perTick, left + (double) (now - renewedAt) * perTick / TICK_NANOS);
        renewedAt = now;
    }
}
