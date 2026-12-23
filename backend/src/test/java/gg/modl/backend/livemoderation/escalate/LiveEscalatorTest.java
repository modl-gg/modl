package gg.modl.backend.livemoderation.escalate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.analysis.ChatLineEvidence;
import gg.modl.backend.ai.analysis.ModerationVerdict;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.analysis.SpeakerHandles;
import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.model.AiCallFailure;
import gg.modl.backend.ai.model.AiCompleter;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiOutcome;
import gg.modl.backend.ai.model.AiProviderDefinition;
import gg.modl.backend.ai.model.AiRequestShape;
import gg.modl.backend.ai.prompt.ModerationPromptBuilder;
import gg.modl.backend.ai.service.AiAnalysisResponseParser;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.budget.LiveUsage;
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.support.MutableClock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LiveEscalatorTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final ReportEvidence EVIDENCE = new ReportEvidence(List.of(
        new ChatLineEvidence("L1", 0, NOW.toEpochMilli(), SpeakerHandles.SUBJECT, "you are awful")));
    private static final List<AIPunishmentConfig> OFFERED = List.of(mock(AIPunishmentConfig.class));

    private final LiveModelConnection connection = mock(LiveModelConnection.class);
    private final LiveUsage usage = mock(LiveUsage.class);
    private final AiCompleter completer = mock(AiCompleter.class);
    private final ModerationPromptBuilder prompts = mock(ModerationPromptBuilder.class);
    private final AiAnalysisResponseParser parser = mock(AiAnalysisResponseParser.class);
    private final UsageGuard.Admitted admitted = mock(UsageGuard.Admitted.class);
    private final MutableClock clock = new MutableClock(NOW);
    private final LiveEscalator escalator = new LiveEscalator(connection, usage, completer, prompts, parser, new LiveStats(clock), clock);

    @BeforeEach
    void setUp() {
        AiProviderDefinition provider = mock(AiProviderDefinition.class);
        when(provider.id()).thenReturn("openai");
        AiConnection ai = mock(AiConnection.class);
        when(ai.provider()).thenReturn(provider);
        when(connection.ready()).thenReturn(Optional.of(ai));
        when(prompts.buildModerationPrompt(any(), anyList()))
            .thenReturn(new ModerationPromptBuilder.ModerationPrompt("system", "user", List.of("4"), EVIDENCE));
        when(usage.admit(any(), anyLong())).thenReturn(new UsageGuard.Admission(admitted, null, false, null));
    }

    @Test
    void aParsedVerdictIsReturnedAndCountsAsSuccess() {
        ModerationVerdict verdict = new ModerationVerdict(AIAnalysisResult.builder().analysis("abusive").createdAt(NOW).rawResponse("{}")
            .build(), List.of(), EVIDENCE);
        when(completer.complete(any(), any(), any(), any())).thenReturn(new AiOutcome.Completed("{}", mock(AiRequestShape.class)));
        when(parser.parse(any(), anyList(), any(), any())).thenReturn(Optional.of(verdict));

        assertThat(escalator.escalate(EVIDENCE, OFFERED, LiveUsageLimits.DEFAULTS)).map(LiveVerdict::verdict).contains(verdict);
        verify(admitted).succeeded();
    }

    @Test
    void anUnparsableAnswerIsAnInvalidResponse() {
        when(completer.complete(any(), any(), any(), any())).thenReturn(new AiOutcome.Completed("nonsense", mock(AiRequestShape.class)));
        when(parser.parse(any(), anyList(), any(), any())).thenReturn(Optional.empty());

        assertThat(escalator.escalate(EVIDENCE, OFFERED, LiveUsageLimits.DEFAULTS)).isEmpty();
        verify(admitted).failed(AiFailureKind.INVALID_RESPONSE);
    }

    @Test
    void aProviderFailureReturnsNothing() {
        when(completer.complete(any(), any(), any(), any()))
            .thenReturn(new AiOutcome.Failed(AiCallFailure.of(AiFailureKind.RATE_LIMITED), mock(AiRequestShape.class)));

        assertThat(escalator.escalate(EVIDENCE, OFFERED, LiveUsageLimits.DEFAULTS)).isEmpty();
        verify(admitted).failed(AiFailureKind.RATE_LIMITED);
    }

    @Test
    void aRefusedBudgetNeverCallsTheModel() {
        when(usage.admit(any(), anyLong())).thenReturn(new UsageGuard.Admission(null, AiFailureKind.DAILY_BUDGET, false, null));

        assertThat(escalator.escalate(EVIDENCE, OFFERED, LiveUsageLimits.DEFAULTS)).isEmpty();
        verify(completer, never()).complete(any(), any(), any(), any());
    }

    @Test
    void withoutOfferedTypesNothingIsSent() {
        assertThat(escalator.escalate(EVIDENCE, List.of(), LiveUsageLimits.DEFAULTS)).isEmpty();
        verify(usage, never()).admit(any(), anyLong());
    }
}
