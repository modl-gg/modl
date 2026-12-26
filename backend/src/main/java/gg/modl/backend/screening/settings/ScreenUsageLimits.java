package gg.modl.backend.screening.settings;

public record ScreenUsageLimits(long linesPerDay, long tokensPerDay, int concurrentCalls) {
    public static final int MAX_CONCURRENT_CALLS = 16;
    public static final ScreenUsageLimits DEFAULTS = new ScreenUsageLimits(500_000, 5_000_000, 2);

    public boolean withinBounds() {
        return linesPerDay >= 1 && linesPerDay <= 100_000_000
            && tokensPerDay >= 1 && tokensPerDay <= 1_000_000_000
            && concurrentCalls >= 1 && concurrentCalls <= MAX_CONCURRENT_CALLS;
    }
}
