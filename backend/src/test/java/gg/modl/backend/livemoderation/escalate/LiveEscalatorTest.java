package gg.modl.backend.livemoderation.escalate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import gg.modl.backend.ai.model.AiTokenUsage;
import gg.modl.backend.ai.prompt.ModerationPromptBuilder;
import gg.modl.backend.ai.service.AiAnalysisResponseParser;
import gg.modl.backend.ai.usage.ReportAnalysisPriority;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.budget.LiveUsage;
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.support.MutableClock;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LiveEscalatorTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final ReportEvidence EVIDENCE = new ReportEvidence(List.of(
        new ChatLineEvidence("L1", 0, NOW.toEpochMilli(), SpeakerHandles.SUBJECT, "you are awful")));
    private static final ReportEvidence OTHER = new ReportEvidence(List.of(
        new ChatLineEvidence("L2", 0, NOW.toEpochMilli(), SpeakerHandles.SUBJECT, "nice game")));
    private static final List<AIPunishmentConfig> OFFERED = List.of(mock(AIPunishmentConfig.class));

    private final LiveModelConnection connection = mock(LiveModelConnection.class);
    private final LiveUsage usage = mock(LiveUsage.class);
    private final AiCompleter completer = mock(AiCompleter.class);
    private final ModerationPromptBuilder prompts = mock(ModerationPromptBuilder.class);
    private final AiAnalysisResponseParser parser = mock(AiAnalysisResponseParser.class);
    private final UsageGuard.Admitted admitted = mock(UsageGuard.Admitted.class);
    private final MutableClock clock = new MutableClock(NOW);
    private final ReportAnalysisPriority priority = new ReportAnalysisPriority();
    private final LiveStats stats = new LiveStats(clock);
    private final LiveEscalator escalator = new LiveEscalator(connection, usage, completer, prompts, parser, priority, stats, clock);

    @BeforeEach
    void setUp() {
        AiProviderDefinition provider = mock(AiProviderDefinition.class);
        when(provider.id()).thenReturn("openai");
        AiConnection ai = mock(AiConnection.class);
        when(ai.provider()).thenReturn(provider);
        when(connection.ready()).thenReturn(Optional.of(ai));
        when(prompts.buildEpisodesPrompt(anyList(), anyList())).thenAnswer(call -> {
            List<ReportEvidence> episodes = call.getArgument(0);
            Map<String, ReportEvidence> byId = new LinkedHashMap<>();
            for (int index = 0; index < episodes.size(); index++) {
                byId.put("E" + (index + 1), episodes.get(index));
            }
            return new ModerationPromptBuilder.EpisodesPrompt("system", "user", List.of("4"), byId);
        });
        when(usage.admit(any(), anyLong())).thenReturn(new UsageGuard.Admission(admitted, null, false, null));
    }

    @Test
    void oneCallJudgesEveryEpisodeAndAlignsTheVerdictsToTheirEpisodes() {
        ModerationVerdict verdict = verdict(EVIDENCE);
        when(completer.complete(any(), any(), any(), any())).thenReturn(new AiOutcome.Completed("{}", mock(AiRequestShape.class), null));
        when(parser.parseEpisodes(any(), anyList(), anyMap(), any())).thenReturn(Map.of("E2", verdict));

        List<Optional<LiveVerdict>> verdicts = escalator.escalate(List.of(OTHER, EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS);

        assertThat(verdicts).hasSize(2);
        assertThat(verdicts.get(0)).isEmpty();
        assertThat(verdicts.get(1)).map(LiveVerdict::verdict).contains(verdict);
        verify(completer, times(1)).complete(any(), any(), any(), any());
        verify(admitted).succeeded();
        assertThat(stats.lastHour(LiveStats.Counter.ESCALATIONS)).isEqualTo(2L);
    }

    @Test
    void theTokensTheProviderReportedAreCounted() {
        when(completer.complete(any(), any(), any(), any()))
            .thenReturn(new AiOutcome.Completed("{}", mock(AiRequestShape.class), new AiTokenUsage(812, 57)));
        when(parser.parseEpisodes(any(), anyList(), anyMap(), any())).thenReturn(Map.of("E1", verdict(EVIDENCE)));

        escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS);

        assertThat(stats.lastHour(LiveStats.Counter.ESCALATION_INPUT_TOKENS)).isEqualTo(812L);
        assertThat(stats.lastHour(LiveStats.Counter.ESCALATION_OUTPUT_TOKENS)).isEqualTo(57L);
    }

    @Test
    void withoutReportedUsageTheOutputIsEstimatedFromTheAnswerNotTheReservation() {
        String answer = "x".repeat(400);
        when(completer.complete(any(), any(), any(), any())).thenReturn(new AiOutcome.Completed(answer, mock(AiRequestShape.class), null));
        when(parser.parseEpisodes(any(), anyList(), anyMap(), any())).thenReturn(Map.of("E1", verdict(EVIDENCE)));

        escalator.escalate(List.of(EVIDENCE, OTHER), OFFERED, LiveUsageLimits.DEFAULTS);

        assertThat(stats.lastHour(LiveStats.Counter.ESCALATION_OUTPUT_TOKENS)).isEqualTo(100L);
    }

    @Test
    void aFailureCountsOnlyTokensTheProviderSpent() {
        AiRequestShape shape = mock(AiRequestShape.class);

        assertThat(LiveEscalator.spent(new AiOutcome.Failed(AiCallFailure.of(AiFailureKind.RATE_LIMITED), shape), 500, 300))
            .isEqualTo(new AiTokenUsage(0, 0));
        assertThat(LiveEscalator.spent(new AiOutcome.Failed(AiCallFailure.of(AiFailureKind.REFUSED), shape), 500, 300))
            .isEqualTo(new AiTokenUsage(500, 0));
        assertThat(LiveEscalator.spent(new AiOutcome.Failed(AiCallFailure.of(AiFailureKind.TRUNCATED), shape), 500, 300))
            .isEqualTo(new AiTokenUsage(500, 300));
    }

    @Test
    void moreThanFiveEpisodesAreRefused() {
        List<ReportEvidence> six = Collections.nCopies(LiveEscalator.MAX_EPISODES_PER_CALL + 1, EVIDENCE);

        assertThatThrownBy(() -> escalator.escalate(six, OFFERED, LiveUsageLimits.DEFAULTS)).isInstanceOf(IllegalArgumentException.class);
        verify(usage, never()).admit(any(), anyLong());
    }

    @Test
    void anUnparsableAnswerIsAnInvalidResponse() {
        when(completer.complete(any(), any(), any(), any())).thenReturn(new AiOutcome.Completed("nonsense", mock(AiRequestShape.class), null));
        when(parser.parseEpisodes(any(), anyList(), anyMap(), any())).thenReturn(Map.of());

        assertThat(escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS)).containsExactly(Optional.empty());
        verify(admitted).failed(AiFailureKind.INVALID_RESPONSE);
    }

    @Test
    void aProviderFailureReturnsNothing() {
        when(completer.complete(any(), any(), any(), any()))
            .thenReturn(new AiOutcome.Failed(AiCallFailure.of(AiFailureKind.RATE_LIMITED), mock(AiRequestShape.class)));

        assertThat(escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS)).containsExactly(Optional.empty());
        verify(admitted).failed(AiFailureKind.RATE_LIMITED);
    }

    @Test
    void aRefusedBudgetNeverCallsTheModel() {
        when(usage.admit(any(), anyLong())).thenReturn(new UsageGuard.Admission(null, AiFailureKind.DAILY_BUDGET, false, null));

        assertThat(escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS)).containsExactly(Optional.empty());
        verify(completer, never()).complete(any(), any(), any(), any());
    }

    @Test
    void withoutOfferedTypesNothingIsSent() {
        assertThat(escalator.escalate(List.of(EVIDENCE), List.of(), LiveUsageLimits.DEFAULTS)).containsExactly(Optional.empty());
        verify(usage, never()).admit(any(), anyLong());
    }

    @Test
    void reportAnalysisInProgressGoesFirst() throws Exception {
        when(completer.complete(any(), any(), any(), any())).thenReturn(new AiOutcome.Completed("{}", mock(AiRequestShape.class), null));
        when(parser.parseEpisodes(any(), anyList(), anyMap(), any())).thenReturn(Map.of("E1", verdict(EVIDENCE)));
        ReportAnalysisPriority.Claim report = priority.claim();
        CompletableFuture<List<Optional<LiveVerdict>>> live = CompletableFuture.supplyAsync(
            () -> escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS));

        Thread.sleep(200);
        verify(usage, never()).admit(any(), anyLong());
        report.close();

        assertThat(live.get(5, TimeUnit.SECONDS)).hasSize(1).first().satisfies(verdict -> assertThat(verdict).isPresent());
    }

    private static ModerationVerdict verdict(ReportEvidence evidence) {
        return new ModerationVerdict(AIAnalysisResult.builder().analysis("abusive").createdAt(NOW).rawResponse("{}").build(), List.of(),
            evidence);
    }
}
