package gg.modl.backend.livemoderation.screen;

import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public record ScreenScores(Map<String, Double> categories) {
    public static final ScreenScores NONE = new ScreenScores(Map.of());

    private static final Comparator<Map.Entry<String, Double>> WEAKEST_FIRST =
        Map.Entry.<String, Double>comparingByValue().thenComparing(Map.Entry.comparingByKey());

    public ScreenScores {
        categories = Map.copyOf(categories);
    }

    public List<Map.Entry<String, Double>> flagged(LiveScreenPolicy policy) {
        List<Map.Entry<String, Double>> over = categories.entrySet().stream()
            .filter(entry -> entry.getValue() >= policy.thresholdFor(entry.getKey()))
            .sorted(WEAKEST_FIRST.reversed())
            .toList();
        Stream<Map.Entry<String, Double>> strongestOfEachAlert = Arrays.stream(LiveAlertKind.values())
            .flatMap(kind -> over.stream().filter(entry -> kind.covers(entry.getKey())).limit(1));
        return Stream.concat(over.stream().limit(1), strongestOfEachAlert).distinct().toList();
    }
}
