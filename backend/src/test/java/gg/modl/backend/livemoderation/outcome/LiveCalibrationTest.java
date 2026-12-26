package gg.modl.backend.livemoderation.outcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.escalate.LiveModelConnection;
import gg.modl.backend.livemoderation.rules.LiveRuleCompiler;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningConnectionState;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.AiPunishmentEligibility;
import gg.modl.backend.support.TestServers;
import java.net.URI;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LiveCalibrationTest {
    private static final AIPunishmentConfig CHAT_ABUSE = new AIPunishmentConfig("6", "Chat Abuse", "Spam and profanity", true);
    private static final AIPunishmentConfig ANTI_SOCIAL = new AIPunishmentConfig("7", "Anti-Social", "Harassment", true);

    private final ScreeningSettingsService screening = mock(ScreeningSettingsService.class);
    private final LiveModelConnection liveModel = mock(LiveModelConnection.class);
    private final AIModerationSettingsService aiSettings = mock(AIModerationSettingsService.class);
    private final AiPunishmentEligibility eligibility = mock(AiPunishmentEligibility.class);
    private final InstanceContext instance = mock(InstanceContext.class);
    private final LiveCalibration calibration = new LiveCalibration(screening, liveModel, new LiveRuleCompiler(), aiSettings, eligibility,
        instance);

    @BeforeEach
    void setUp() {
        when(instance.instance()).thenReturn(TestServers.server("server", "owner@example.com"));
        when(liveModel.fingerprint()).thenReturn("live-model");
        screenedBy("https://guard.example/team-a/v1", "guard");
        offers(CHAT_ABUSE, ANTI_SOCIAL);
    }

    @Test
    void theOrderOfTheOfferedTypesDoesNotMatter() {
        String first = fingerprint();

        offers(ANTI_SOCIAL, CHAT_ABUSE);

        assertThat(fingerprint()).isEqualTo(first);
    }

    @Test
    void everythingTheModelsDecideWithStartsANewCount() {
        Set<String> seen = new HashSet<>(Set.of(fingerprint()));

        screenedBy("https://guard.example/team-b/v1", "guard");
        assertThat(seen.add(fingerprint())).isTrue();
        screenedBy("https://guard.example/team-b/v1", "guard-2");
        assertThat(seen.add(fingerprint())).isTrue();
        when(liveModel.fingerprint()).thenReturn("another-live-model");
        assertThat(seen.add(fingerprint())).isTrue();
        offers(CHAT_ABUSE.toBuilder().aiDescription("Spam only").build(), ANTI_SOCIAL);
        assertThat(seen.add(fingerprint())).isTrue();
        offers(CHAT_ABUSE.toBuilder().aiDescription("Spam only").build());
        assertThat(seen.add(fingerprint())).isTrue();
    }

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

    private String fingerprint() {
        return calibration.fingerprint(LiveModerationSettings.DEFAULTS);
    }

    private void screenedBy(String baseUrl, String model) {
        ScreeningConnection connection = new ScreeningConnection(ScreeningKind.GUARD_MODEL, URI.create(baseUrl), null, model);
        ScreeningConnectionState state = mock(ScreeningConnectionState.class);
        when(state.ready()).thenReturn(Optional.of(connection));
        when(screening.state()).thenReturn(state);
    }

    private void offers(AIPunishmentConfig... types) {
        when(eligibility.offered(any(), any())).thenReturn(List.of(types));
    }
}
