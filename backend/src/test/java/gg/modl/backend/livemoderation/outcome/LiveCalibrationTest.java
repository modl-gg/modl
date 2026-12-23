package gg.modl.backend.livemoderation.outcome;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import gg.modl.backend.screening.settings.ScreeningKind;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LiveCalibrationTest {
    @Test
    void theThresholdPartIgnoresTheOrderTheThresholdsWereSavedIn() {
        Map<String, Double> forward = new LinkedHashMap<>();
        forward.put("harassment", 0.7);
        forward.put("hate", 0.6);
        Map<String, Double> backward = new LinkedHashMap<>();
        backward.put("hate", 0.6);
        backward.put("harassment", 0.7);

        assertThat(LiveCalibration.effectiveThresholds(ScreeningKind.MODERATION_API, new LiveScreenPolicy(forward, 10)))
            .isEqualTo(LiveCalibration.effectiveThresholds(ScreeningKind.MODERATION_API, new LiveScreenPolicy(backward, 10)));
    }

    @Test
    void aStoredDefaultCalibratesLikeAMissingThreshold() {
        Map<String, Double> explicit = Map.of("harassment", LiveScreenPolicy.DEFAULT_THRESHOLD);

        assertThat(LiveCalibration.effectiveThresholds(ScreeningKind.MODERATION_API, new LiveScreenPolicy(explicit, 10)))
            .isEqualTo(LiveCalibration.effectiveThresholds(ScreeningKind.MODERATION_API, LiveScreenPolicy.DEFAULTS));
    }

    @Test
    void aChangedThresholdChangesTheCalibration() {
        assertThat(LiveCalibration.effectiveThresholds(ScreeningKind.MODERATION_API, new LiveScreenPolicy(Map.of("hate", 0.5), 10)))
            .isNotEqualTo(LiveCalibration.effectiveThresholds(ScreeningKind.MODERATION_API, LiveScreenPolicy.DEFAULTS));
    }
}
