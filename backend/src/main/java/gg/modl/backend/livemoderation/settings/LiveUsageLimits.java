package gg.modl.backend.livemoderation.settings;

public record LiveUsageLimits(int callsPerHour, int callsPerDay, long tokensPerDay, int concurrentCalls,
                              int playerCooldownSeconds) {
    public static final int MAX_CONCURRENT_CALLS = 8;
    public static final LiveUsageLimits DEFAULTS = new LiveUsageLimits(200, 2_000, 1_000_000, 1, 300);

    public boolean withinBounds() {
        return callsPerHour >= 1 && callsPerHour <= 100_000
            && callsPerDay >= 1 && callsPerDay <= 1_000_000
            && tokensPerDay >= 1 && tokensPerDay <= 1_000_000_000
            && concurrentCalls >= 1 && concurrentCalls <= MAX_CONCURRENT_CALLS
            && playerCooldownSeconds >= 0 && playerCooldownSeconds <= 86_400;
    }
}
