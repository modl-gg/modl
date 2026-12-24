package gg.modl.backend.livemoderation.screen;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ScreenScoresTest {
    @Test
    void onlyTheStrongestCategoryIsFlaggedWhenNoneAlerts() {
        ScreenScores scores = new ScreenScores(Map.of("harassment", 0.95, "hate", 0.9, "sexual", 0.1));

        assertThat(scores.flagged(LiveScreenPolicy.DEFAULTS)).containsExactly(Map.entry("harassment", 0.95));
    }

    @Test
    void anAlertCategoryIsFlaggedBesideAStrongerOne() {
        ScreenScores scores = new ScreenScores(Map.of("harassment", 0.95, "self-harm", 0.81, "self-harm/intent", 0.85, "violence", 0.9,
            "hate/threatening", 0.5));

        assertThat(scores.flagged(LiveScreenPolicy.DEFAULTS)).containsExactly(
            Map.entry("harassment", 0.95), Map.entry("self-harm/intent", 0.85), Map.entry("violence", 0.9));
    }

    @Test
    void anAlertCategoryThatIsTheStrongestIsFlaggedOnce() {
        ScreenScores scores = new ScreenScores(Map.of("self-harm", 0.99, "harassment", 0.9));

        assertThat(scores.flagged(LiveScreenPolicy.DEFAULTS)).containsExactly(Map.entry("self-harm", 0.99));
    }

    @Test
    void nothingBelowTheThresholdIsFlagged() {
        assertThat(new ScreenScores(Map.of("self-harm", 0.79)).flagged(LiveScreenPolicy.DEFAULTS)).isEmpty();
    }
}
