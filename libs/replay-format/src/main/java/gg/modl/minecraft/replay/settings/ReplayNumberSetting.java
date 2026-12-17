package gg.modl.minecraft.replay.settings;

public enum ReplayNumberSetting {
    WINDOW_SECONDS(10, 300, 60),
    RADIUS_BLOCKS(16, 128, 64),
    MEMORY_BUDGET_MB(16, 1024, 64);

    private final int min;
    private final int max;
    private final int defaultValue;

    ReplayNumberSetting(int min, int max, int defaultValue) {
        this.min = min;
        this.max = max;
        this.defaultValue = defaultValue;
    }

    public int min() {
        return min;
    }

    public int max() {
        return max;
    }

    public int defaultValue() {
        return defaultValue;
    }

    public boolean accepts(int value) {
        return value >= min && value <= max;
    }

    public int bounded(int value) {
        if (value <= 0) return defaultValue;
        return Math.max(min, Math.min(max, value));
    }
}
