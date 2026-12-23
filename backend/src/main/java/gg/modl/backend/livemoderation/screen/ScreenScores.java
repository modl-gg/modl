package gg.modl.backend.livemoderation.screen;

import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import java.util.Map;
import java.util.Optional;

public record ScreenScores(Map<String, Double> categories) {
    public static final ScreenScores NONE = new ScreenScores(Map.of());

    public ScreenScores {
        categories = Map.copyOf(categories);
    }

    public Optional<Map.Entry<String, Double>> strongestOver(LiveScreenPolicy policy) {
        return categories.entrySet().stream()
            .filter(entry -> entry.getValue() >= policy.thresholdFor(entry.getKey()))
            .max(Map.Entry.<String, Double>comparingByValue().thenComparing(Map.Entry.comparingByKey()));
    }
}
