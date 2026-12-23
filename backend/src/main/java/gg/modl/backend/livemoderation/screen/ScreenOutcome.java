package gg.modl.backend.livemoderation.screen;

import gg.modl.backend.screening.settings.ScreeningKind;
import java.util.Map;

public record ScreenOutcome(ScreeningKind kind, Map<String, ScreenScores> scores, boolean limited) {
    public static ScreenOutcome rulesOnly(boolean limited) {
        return new ScreenOutcome(ScreeningKind.NONE, Map.of(), limited);
    }

    public ScreenOutcome {
        scores = Map.copyOf(scores);
    }

    public ScreenScores of(String subjectPlayerId) {
        ScreenScores found = scores.get(subjectPlayerId);
        return found == null ? ScreenScores.NONE : found;
    }

    public boolean classifiesSeparately() {
        return kind == ScreeningKind.MODERATION_API;
    }
}
