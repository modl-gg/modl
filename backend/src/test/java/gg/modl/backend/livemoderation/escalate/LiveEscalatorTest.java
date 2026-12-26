package gg.modl.backend.livemoderation.escalate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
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
import gg.modl.backend.ai.capability.UsageUnit;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.model.AiAttemptGate;
import gg.modl.backend.ai.model.AiCallFailure;
import gg.modl.backend.ai.model.AiCompleter;
import gg.modl.backend.ai.model.AiCompletionRequest;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiOutcome;
import gg.modl.backend.ai.model.AiProviderDefinition;
import gg.modl.backend.ai.model.AiRequestShape;
import gg.modl.backend.ai.model.AiTokenUsage;
import gg.modl.backend.ai.prompt.ModerationPromptBuilder;
import gg.modl.backend.ai.protocol.AiShapeMemory;
import gg.modl.backend.ai.service.AiAnalysisResponseParser;
import gg.modl.backend.ai.usage.ReportAnalysisPriority;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.budget.LiveUsage;
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.sql.TestDialects;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;

class LiveEscalatorTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final ReportEvidence EVIDENCE = new ReportEvidence(List.of(
        new ChatLineEvidence("L1", 0, NOW.toEpochMilli(), SpeakerHandles.SUBJECT, "you are awful")));
    private static final ReportEvidence OTHER = new ReportEvidence(List.of(
        new ChatLineEvidence("L2", 0, NOW.toEpochMilli(), SpeakerHandles.SUBJECT, "nice game")));
    private static final UsageUnit NOTHING = new UsageUnit.CallsAndTokens(0, 0);
    private static final List<AIPunishmentConfig> OFFERED = List.of(mock(AIPunishmentConfig.class));

    private final LiveModelConnection connection = mock(LiveModelConnection.class);
    private final LiveUsage usage = mock(LiveUsage.class);
    private final AiCompleter completer = mock(AiCompleter.class);
    private final AiShapeMemory shapeMemory = mock(AiShapeMemory.class);
    private final ModerationPromptBuilder prompts = mock(ModerationPromptBuilder.class);
    private final AiAnalysisResponseParser parser = mock(AiAnalysisResponseParser.class);
    private final UsageGuard.Admitted admitted = mock(UsageGuard.Admitted.class);
    private final AiAttemptGate sends = mock(AiAttemptGate.class);
    private final MutableClock clock = new MutableClock(NOW);
    private final ReportAnalysisPriority priority = new ReportAnalysisPriority();
    private final LiveStats stats = new LiveStats(clock);
    private final LiveEscalator escalator = new LiveEscalator(connection, usage, completer, shapeMemory, prompts, parser, priority,
        stats, clock);

    @BeforeEach
    void setUp() {
        AiProviderDefinition provider = mock(AiProviderDefinition.class);
        when(provider.id()).thenReturn("openai");
        AiConnection ai = mock(AiConnection.class);
        when(ai.provider()).thenReturn(provider);
        when(connection.ready()).thenReturn(Optional.of(ai));
        when(connection.maxOutputTokens()).thenReturn(4_096);
        when(prompts.buildEpisodesPrompt(anyList(), anyList())).thenAnswer(call -> {
            List<ReportEvidence> episodes = call.getArgument(0);
            Map<String, ReportEvidence> byId = new LinkedHashMap<>();
            for (int index = 0; index < episodes.size(); index++) {
                byId.put("E" + (index + 1), episodes.get(index));
            }
            return new ModerationPromptBuilder.EpisodesPrompt("system", "user", List.of("4"), byId);
        });
        when(usage.admit(any(), anyLong())).thenReturn(new UsageGuard.Admission(admitted, null, false, null));
        when(usage.meteredSends(any())).thenReturn(sends);
        when(sends.admit()).thenReturn(Optional.empty());
    }

    @Test
    void oneCallJudgesEveryEpisodeAndAlignsTheVerdictsToTheirEpisodes() {
        ModerationVerdict verdict = verdict(EVIDENCE);
        answers("{}", null);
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
        answers("{}", new AiTokenUsage(812, 57));
        when(parser.parseEpisodes(any(), anyList(), anyMap(), any())).thenReturn(Map.of("E1", verdict(EVIDENCE)));

        escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS);

        assertThat(stats.lastHour(LiveStats.Counter.ESCALATION_INPUT_TOKENS)).isEqualTo(812L);
        assertThat(stats.lastHour(LiveStats.Counter.ESCALATION_OUTPUT_TOKENS)).isEqualTo(57L);
        verify(admitted).settle(new UsageUnit.CallsAndTokens(0, 869));
    }

    @Test
    void theReservationExpectsAShortAnswerAndTheRequestCarriesTheOwnersLimit() {
        answers("{}", null);
        when(parser.parseEpisodes(any(), anyList(), anyMap(), any())).thenReturn(Map.of("E1", verdict(EVIDENCE)));

        escalator.escalate(List.of(EVIDENCE, OTHER), OFFERED, LiveUsageLimits.DEFAULTS);

        verify(usage).admit(LiveUsageLimits.DEFAULTS, ("system".length() + "user".length()) / 4 + 2 * 300L);
        ArgumentCaptor<AiCompletionRequest> request = ArgumentCaptor.forClass(AiCompletionRequest.class);
        verify(completer).complete(any(), request.capture(), any(), any());
        assertThat(request.getValue().maxOutputTokens()).isEqualTo(4_096);
    }

    @Test
    void aCallThatNeverReachedTheProviderCostsNothing() {
        fails(AiFailureKind.CONNECT);

        escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS);

        verify(admitted).settle(NOTHING);
    }

    @Test
    void aBudgetThatRefusesTheFirstSendCountsNoEscalation() {
        when(sends.admit()).thenReturn(Optional.of(AiFailureKind.HOURLY_BUDGET));
        when(completer.complete(any(), any(), any(), any())).thenAnswer(call -> {
            Optional<AiFailureKind> refused = call.<AiAttemptGate>getArgument(3).admit();
            return new AiOutcome.Failed(AiCallFailure.of(refused.orElseThrow()), mock(AiRequestShape.class));
        });

        assertThat(escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS)).containsExactly(Optional.empty());

        assertThat(stats.lastHour(LiveStats.Counter.ESCALATIONS)).isZero();
        verify(admitted).settle(NOTHING);
    }

    @Test
    void onlyAnAnswerThatParsedIsRememberedAsARequestFormat() {
        AiRequestShape shape = answers("{}", null);
        when(parser.parseEpisodes(any(), anyList(), anyMap(), any())).thenReturn(Map.of()).thenReturn(Map.of("E1", verdict(EVIDENCE)));

        escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS);
        verify(shapeMemory, never()).remember(any(), any(), any());

        escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS);
        verify(shapeMemory).remember(connection.ready().orElseThrow(), shape, NOW);
    }

    @Test
    void oneRefusedEpisodeLeavesTheOthersTheirVerdict() {
        ModerationVerdict verdict = verdict(EVIDENCE);
        when(completer.complete(any(), any(), any(), any())).thenAnswer(send(AiFailureKind.REFUSED))
            .thenAnswer(send(AiFailureKind.REFUSED))
            .thenReturn(new AiOutcome.Completed("{}", mock(AiRequestShape.class), null));
        when(parser.parseEpisodes(any(), anyList(), anyMap(), any())).thenReturn(Map.of("E1", verdict));

        List<Optional<LiveVerdict>> verdicts = escalator.escalate(List.of(OTHER, EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS);

        assertThat(verdicts.get(0)).isEmpty();
        assertThat(verdicts.get(1)).map(LiveVerdict::evidence).contains(EVIDENCE);
        verify(usage, times(3)).admit(any(), anyLong());
        assertThat(stats.lastHour(LiveStats.Counter.ESCALATIONS)).isEqualTo(2L);
    }

    @Test
    void aSingleTruncatedEpisodeIsNotAskedAgain() {
        fails(AiFailureKind.TRUNCATED);

        assertThat(escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS)).containsExactly(Optional.empty());

        verify(completer, times(1)).complete(any(), any(), any(), any());
    }

    @Test
    void anEmptyBudgetEndsTheSplit() {
        fails(AiFailureKind.FILTERED);
        when(usage.admit(any(), anyLong())).thenReturn(new UsageGuard.Admission(admitted, null, false, null))
            .thenReturn(new UsageGuard.Admission(null, AiFailureKind.DAILY_BUDGET, false, null));

        assertThat(escalator.escalate(List.of(EVIDENCE, OTHER), OFFERED, LiveUsageLimits.DEFAULTS)).hasSize(2).allMatch(Optional::isEmpty);

        verify(completer, times(1)).complete(any(), any(), any(), any());
        verify(usage, times(2)).admit(any(), anyLong());
    }

    @Test
    void everySendIsCharged(@TempDir Path dataDirectory) {
        try (InstanceTestKit kit = InstanceTestKit.start(TestDialects.SQLITE, dataDirectory)) {
            LiveUsage real = new LiveUsage(kit.documents(), kit.unitOfWork(), clock);
            LiveUsageLimits limits = new LiveUsageLimits(2, 2_000, 1_000_000, 1, 300);
            LiveEscalator metered = new LiveEscalator(connection, real, completer, shapeMemory, prompts, parser, priority, stats, clock);
            when(completer.complete(any(), any(), any(), any())).thenAnswer(call -> {
                AiAttemptGate gate = call.getArgument(3);
                Optional<AiFailureKind> refused = gate.admit();
                while (refused.isEmpty()) {
                    refused = gate.admit();
                }
                return new AiOutcome.Failed(AiCallFailure.of(refused.get()), mock(AiRequestShape.class));
            });

            metered.escalate(List.of(EVIDENCE), OFFERED, limits);

            assertThat(real.share(new LiveUsageLimits(4, 2_000, 1_000_000, 1, 300)).fraction()).isEqualTo(0.5);
            assertThat(real.share(limits).fraction()).isEqualTo(1.0);
        }
    }

    @Test
    void withoutReportedUsageTheOutputIsEstimatedFromTheAnswerNotTheReservation() {
        String answer = "x".repeat(400);
        answers(answer, null);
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
        answers("nonsense", null);
        when(parser.parseEpisodes(any(), anyList(), anyMap(), any())).thenReturn(Map.of());

        assertThat(escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS)).containsExactly(Optional.empty());
        verify(admitted).failed(eq(AiFailureKind.INVALID_RESPONSE), any());
    }

    @Test
    void aProviderFailureReturnsNothing() {
        fails(AiFailureKind.RATE_LIMITED);

        assertThat(escalator.escalate(List.of(EVIDENCE), OFFERED, LiveUsageLimits.DEFAULTS)).containsExactly(Optional.empty());
        verify(admitted).failed(AiFailureKind.RATE_LIMITED, NOTHING);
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
    void onlyTheReportsOpenOnArrivalAreAwaited() throws Exception {
        ReportAnalysisPriority.Claim earlier = priority.claim();
        CompletableFuture<Boolean> ready = new CompletableFuture<>();
        Thread live = Thread.ofPlatform().start(() -> ready.complete(escalator.awaitReports()));
        awaitWaiting(live);
        try (ReportAnalysisPriority.Claim ignored = priority.claim()) {
            earlier.close();

            assertThat(ready.get(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void anInterruptEndsTheWait() throws Exception {
        try (ReportAnalysisPriority.Claim ignored = priority.claim()) {
            CompletableFuture<Boolean> ready = new CompletableFuture<>();
            Thread live = Thread.ofPlatform().start(() -> ready.complete(escalator.awaitReports()));
            awaitWaiting(live);

            live.interrupt();

            assertThat(ready.get(5, TimeUnit.SECONDS)).isFalse();
        }
    }

    private static void awaitWaiting(Thread thread) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (thread.getState() != Thread.State.TIMED_WAITING) {
            assertThat(System.nanoTime()).isLessThan(deadline);
            Thread.onSpinWait();
        }
    }

    private AiRequestShape answers(String text, @Nullable AiTokenUsage reported) {
        AiRequestShape shape = mock(AiRequestShape.class);
        when(completer.complete(any(), any(), any(), any())).thenAnswer(call -> {
            call.<AiAttemptGate>getArgument(3).admit();
            return new AiOutcome.Completed(text, shape, reported);
        });
        return shape;
    }

    private void fails(AiFailureKind kind) {
        when(completer.complete(any(), any(), any(), any())).thenAnswer(send(kind));
    }

    private static Answer<AiOutcome> send(AiFailureKind kind) {
        return call -> {
            call.<AiAttemptGate>getArgument(3).admit();
            return new AiOutcome.Failed(AiCallFailure.of(kind), mock(AiRequestShape.class));
        };
    }

    private static ModerationVerdict verdict(ReportEvidence evidence) {
        return new ModerationVerdict(AIAnalysisResult.builder().analysis("abusive").createdAt(NOW).build(), List.of(),
            evidence);
    }
}
