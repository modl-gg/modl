package gg.modl.backend.status.facts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiConnectionState;
import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.escalate.LiveEscalator;
import gg.modl.backend.livemoderation.settings.LiveChatMode;
import gg.modl.backend.livemoderation.settings.LiveEscalationPolicy;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveOutcomePolicy;
import gg.modl.backend.livemoderation.settings.LiveRaidPolicy;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument;
import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.livemoderation.settings.LiveVoicePolicy;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.AiPunishmentEligibility;
import gg.modl.backend.status.StatusFact;
import gg.modl.backend.status.StatusItem;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AiModerationStatusFactsTest {
    private final Server server = mock(Server.class);
    private final InstanceContext instanceContext = mock(InstanceContext.class);
    private final AiConnectionState connection = mock(AiConnectionState.class);
    private final AiConnections connections = mock(AiConnections.class);
    private final AIModerationSettingsService moderationSettings = mock(AIModerationSettingsService.class);
    private final AiPunishmentEligibility eligibility = mock(AiPunishmentEligibility.class);
    private final LiveModerationSettingsStore liveSettings = mock(LiveModerationSettingsStore.class);
    private final LiveEscalator escalator = mock(LiveEscalator.class);
    private final AiModerationStatusFacts facts = new AiModerationStatusFacts(instanceContext, connections, moderationSettings,
        eligibility, liveSettings, escalator);

    @BeforeEach
    void setUp() {
        when(instanceContext.instance()).thenReturn(server);
        when(connections.state()).thenReturn(connection);
        when(connection.ready()).thenReturn(Optional.of(mock(AiConnection.class)));
        when(escalator.available()).thenReturn(true);
        when(liveSettings.current()).thenReturn(LiveModerationSettings.DEFAULTS);
        review(false);
        offered();
    }

    @Test
    void nothingIsReportedAsMissingWhileNoAiReadsAnything() {
        assertThat(facts.facts()).containsExactly(StatusItem.AI_PUNISHMENT_TYPES.ok("off"));
    }

    @Test
    void theOfferedTypesAreCounted() {
        review(true);
        offered(mock(AIPunishmentConfig.class), mock(AIPunishmentConfig.class));

        assertThat(facts.facts()).containsExactly(StatusItem.AI_PUNISHMENT_TYPES.ok("2"));
    }

    @Test
    void withoutAnOfferedTypeTheWarningNamesWhatAiSkips() {
        review(true);
        assertThat(facts.facts()).containsExactly(warning("none, so AI skips reports"));

        escalation(LiveChatMode.OBSERVE);
        assertThat(facts.facts()).containsExactly(warning("none, so AI skips reports and live flags"));

        review(false);
        assertThat(facts.facts()).containsExactly(warning("none, so AI skips live flags"));
    }

    @Test
    void liveFlagsCountOnlyWhileTheyReachTheLiveModel() {
        escalation(LiveChatMode.MEASURE);
        assertThat(facts.facts()).containsExactly(StatusItem.AI_PUNISHMENT_TYPES.ok("off"));

        escalation(LiveChatMode.OBSERVE);
        when(escalator.available()).thenReturn(false);
        assertThat(facts.facts()).containsExactly(StatusItem.AI_PUNISHMENT_TYPES.ok("off"));
    }

    @Test
    void aReviewWithoutAReadyProviderIsNotReportedHere() {
        review(true);
        when(connection.ready()).thenReturn(Optional.empty());

        assertThat(facts.facts()).containsExactly(StatusItem.AI_PUNISHMENT_TYPES.ok("off"));
    }

    private void review(boolean enabled) {
        when(moderationSettings.getAIModerationSettings(server))
            .thenReturn(AIModerationSettings.builder().enableAIReview(enabled).build());
    }

    private void offered(AIPunishmentConfig... configs) {
        when(eligibility.offered(any(), any())).thenReturn(List.of(configs));
    }

    private void escalation(LiveChatMode mode) {
        when(liveSettings.current()).thenReturn(new LiveModerationSettings(mode, LiveVoiceMode.OFF, 1L, LiveRuleDocument.DEFAULTS,
            LiveScreenPolicy.DEFAULTS, new LiveEscalationPolicy(true, LiveUsageLimits.DEFAULTS, 20, 120), LiveOutcomePolicy.DEFAULTS,
            LiveRaidPolicy.DEFAULTS, LiveVoicePolicy.DEFAULTS));
    }

    private static StatusFact warning(String value) {
        return StatusItem.AI_PUNISHMENT_TYPES.warning(value);
    }
}
