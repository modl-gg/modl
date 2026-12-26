package gg.modl.backend.livemoderation.screen;

import gg.modl.backend.screening.settings.ScreeningKind;
import java.util.Map;

public record ScreenOutcome(ScreeningKind kind, Map<String, ScreenScores> scores) {
    public static final ScreenOutcome RULES_ONLY = new ScreenOutcome(ScreeningKind.NONE, Map.of());

    public ScreenOutcome {
        scores = Map.copyOf(scores);
    }

    public ScreenScores of(String key) {
        ScreenScores found = scores.get(key);
        return found == null ? ScreenScores.NONE : found;
    }
}
