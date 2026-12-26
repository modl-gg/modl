package gg.modl.backend.livemoderation.settings;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

public record LiveScreenPolicy(Map<String, Double> thresholds, int windowSeconds) {
    public static final double DEFAULT_THRESHOLD = 0.8;
    public static final int MIN_WINDOW_SECONDS = 5;
    public static final int MAX_WINDOW_SECONDS = 30;
    public static final LiveScreenPolicy DEFAULTS = new LiveScreenPolicy(Map.of(), 10);

    public LiveScreenPolicy {
        thresholds = Collections.unmodifiableSortedMap(new TreeMap<>(thresholds == null ? Map.of() : thresholds));
        windowSeconds = Math.max(MIN_WINDOW_SECONDS, Math.min(MAX_WINDOW_SECONDS, windowSeconds));
    }

    LiveScreenPolicy changedBy(LiveScreenPolicy change) {
        Map<String, Double> merged = new TreeMap<>(thresholds);
        merged.putAll(change.thresholds());
        return new LiveScreenPolicy(merged, change.windowSeconds());
    }

    public double thresholdFor(String category) {
        Double configured = thresholds.get(category);
        return configured == null ? DEFAULT_THRESHOLD : configured;
    }
}
