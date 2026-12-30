package gg.modl.backend.livemoderation.screen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.capability.UsageUnit;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiTokenUsage;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.ai.provider.AiProviderCatalog;
import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.screening.protocol.Classification;
import gg.modl.backend.screening.protocol.ScreeningCall;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import gg.modl.backend.screening.settings.ScreeningUse;
import gg.modl.backend.screening.usage.ScreeningUsage;
import gg.modl.backend.support.MutableClock;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class LiveScreeningTest {
    private static final ScreeningConnection MODERATION = new ScreeningConnection(ScreeningKind.MODERATION_API,
        URI.create("https://api.example.com/v1"), "key", "omni-moderation-latest");

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T12:00:00Z"));
    private final ScreeningSettingsService settings = mock(ScreeningSettingsService.class);
    private final ScreeningUsage usage = mock(ScreeningUsage.class);
    private final ScreeningCall call = mock(ScreeningCall.class);
    private final LiveModerationNotices notices = mock(LiveModerationNotices.class);
    private final VerdictCache cache = new VerdictCache();
    private LiveScreening screening;

    @BeforeEach
    void setUp() throws AiCallFailedException {
        uses(MODERATION, false, false);
        when(usage.admit(any())).thenAnswer(invocation -> granted());
        when(call.moderate(any(), anyList(), any())).thenAnswer(invocation -> {
            List<String> inputs = invocation.getArgument(1);
            return inputs.stream().map(input -> Map.of("harassment", 0.5)).toList();
        });
        screening = new LiveScreening(settings, usage, call, cache, notices, new LiveStats(clock), clock);
    }

    @Test
    void fiveHundredPlayersAreScreenedInChunksTheProviderAccepts() throws AiCallFailedException {
        ScreenOutcome outcome = screening.screen(items(500));

        assertThat(outcome.scores()).hasSize(500);
        int chunks = (500 + ScreeningCall.maxItemsPerCall(ScreeningKind.MODERATION_API) - 1)
            / ScreeningCall.maxItemsPerCall(ScreeningKind.MODERATION_API);
        verify(call, times(chunks)).moderate(any(), anyList(), any());
        verify(usage, times(chunks)).admit(any());
    }

    @Test
    void twoPartsOfOnePlayerAreScoredApart() throws AiCallFailedException {
        doAnswer(invocation -> invocation.<List<String>>getArgument(1).stream()
            .map(input -> Map.of("harassment", input.equals("fine") ? 0.1 : 0.9)).toList()).when(call).moderate(any(), anyList(), any());

        ScreenOutcome outcome = screening.screen(List.of(new ScreenItem("p1#1", List.of("fine")), new ScreenItem("p1#2", List.of("awful"))));

        assertThat(outcome.of("p1#1")).isEqualTo(new ScreenScores(Map.of("harassment", 0.1)));
        assertThat(outcome.of("p1#2")).isEqualTo(new ScreenScores(Map.of("harassment", 0.9)));
    }

    @Test
    void cachedPlayersAreNotScreenedAgain() throws AiCallFailedException {
        screening.screen(items(10));

        ScreenOutcome again = screening.screen(items(10));

        assertThat(again.scores()).hasSize(10);
        verify(call, times(1)).moderate(any(), anyList(), any());
    }

    @Test
    void aVerdictIsNotReusedForAnotherConnection() throws AiCallFailedException {
        screening.screen(items(10));
        ScreeningConnection moved = new ScreeningConnection(ScreeningKind.MODERATION_API,
            URI.create("https://other.example.com/v1"), "key", "omni-moderation-latest");
        uses(moved, false, false);

        screening.screen(items(10));

        verify(call, times(2)).moderate(any(), anyList(), any());
    }

    @Test
    void aConnectionChangeClearsTheCachedVerdicts() throws AiCallFailedException {
        screening.screen(items(10));

        new LiveScreeningReset(cache, event -> { }).screeningConnectionChanged();
        screening.screen(items(10));

        verify(call, times(2)).moderate(any(), anyList(), any());
    }

    @Test
    void aDailyRefusalStopsTheWindowAndIsAnnounced() throws AiCallFailedException {
        when(usage.admit(any())).thenReturn(granted(), refused(AiFailureKind.DAILY_BUDGET));

        ScreenOutcome outcome = screening.screen(items(100));

        assertThat(outcome.scores()).hasSize(ScreeningCall.maxItemsPerCall(ScreeningKind.MODERATION_API));
        verify(call, times(1)).moderate(any(), anyList(), any());
        verify(notices).screeningLimited(any());
    }

    @Test
    void aRateRefusalStopsTheWindowWithoutANotice() throws AiCallFailedException {
        when(usage.admit(any())).thenReturn(refused(AiFailureKind.RATE_LIMITED));

        ScreenOutcome outcome = screening.screen(items(5));

        assertThat(outcome.scores()).isEmpty();
        verify(call, never()).moderate(any(), anyList(), any());
        verify(notices, never()).screeningLimited(any());
    }

    @Test
    void anUnscoredPlayerIsAskedAgain() throws AiCallFailedException {
        doReturn(List.of(Map.of(), Map.of("harassment", 0.0))).doReturn(List.of(Map.of("harassment", 0.9)))
            .when(call).moderate(any(), anyList(), any());

        assertThat(screening.screen(items(2)).scores()).containsOnlyKeys("player-1");
        assertThat(screening.screen(items(2)).scores()).containsOnlyKeys("player-0", "player-1");
        verify(call).moderate(any(), eq(List.of("line 0")), any());
    }

    @Test
    void aFailedCallReportsWhatItSent() throws AiCallFailedException {
        UsageGuard.Admitted admitted = mock(UsageGuard.Admitted.class);
        when(usage.admit(any())).thenReturn(new UsageGuard.Admission(admitted, null, false, null));
        doThrow(new AiCallFailedException(AiFailureKind.INVALID_RESPONSE)).when(call).moderate(any(), anyList(), any());

        assertThat(screening.screen(items(5)).scores()).isEmpty();

        ArgumentCaptor<UsageUnit.ScreenedLines> charge = ArgumentCaptor.forClass(UsageUnit.ScreenedLines.class);
        verify(usage).admit(charge.capture());
        assertThat(charge.getValue().lines()).isEqualTo(5);
        verify(admitted).failed(AiFailureKind.INVALID_RESPONSE, charge.getValue());
    }

    @Test
    void aFailedChunkLeavesTheOthersTheirScoresAndIsAskedAgain() throws AiCallFailedException {
        doThrow(new AiCallFailedException(AiFailureKind.TIMEOUT)).doAnswer(invocation -> {
            List<String> inputs = invocation.getArgument(1);
            return inputs.stream().map(input -> Map.of("harassment", 0.5)).toList();
        }).when(call).moderate(any(), anyList(), any());
        int chunk = ScreeningCall.maxItemsPerCall(ScreeningKind.MODERATION_API);

        ScreenOutcome outcome = screening.screen(items(2 * chunk));

        assertThat(outcome.scores()).hasSize(chunk).doesNotContainKey("player-0").containsKey("player-" + chunk);
        assertThat(screening.screen(items(2 * chunk)).scores()).hasSize(2 * chunk);
        verify(call, times(3)).moderate(any(), anyList(), any());
    }

    @Test
    void aPublicModelIsNotUsedUntilItsWarningIsAccepted() throws AiCallFailedException {
        for (ScreeningKind kind : List.of(ScreeningKind.GUARD_MODEL, ScreeningKind.AI_MODEL)) {
            ScreeningConnection model = new ScreeningConnection(kind, URI.create("https://model.example/v1"), null, "model");
            uses(model, false, false);

            assertThat(screening.acknowledgementMissing()).isTrue();
            assertThat(screening.activeKind()).isEqualTo(ScreeningKind.NONE);
            assertThat(screening.sendsToPublicProvider()).isFalse();
            assertThat(screening.activeProviderName()).isEmpty();
            assertThat(screening.screen(items(1)).scores()).isEmpty();

            uses(model, false, true);
            assertThat(screening.acknowledgementMissing()).isFalse();
            assertThat(screening.activeKind()).isEqualTo(kind);
            assertThat(screening.sendsToPublicProvider()).isTrue();

            uses(model, true, false);
            assertThat(screening.activeKind()).isEqualTo(kind);
            assertThat(screening.sendsToPublicProvider()).isFalse();
        }
        verifyNoInteractions(call);
    }

    @Test
    void theAiModelIsNamedAfterTheProviderThatGetsTheChat() {
        AiConnection anthropic = new AiConnection(new AiProviderCatalog().find("anthropic").orElseThrow(),
            URI.create("https://api.anthropic.com/v1"), "key", "cheap", null);
        uses(new ScreeningConnection(ScreeningKind.AI_MODEL, anthropic.baseUrl(), "key", "cheap", anthropic), false, true);
        assertThat(screening.activeProviderName()).contains(anthropic.provider().displayName());

        uses(MODERATION, false, false);
        assertThat(screening.activeProviderName()).contains("OpenAI moderation");
    }

    @Test
    void theAiModelIsChargedWhatItUsed() throws AiCallFailedException {
        UsageGuard.Admitted admitted = aiModelAnswers(new Classification(Map.of("i1", Map.of("harassment", 0.9)), null,
            new AiTokenUsage(400, 100)));

        ScreenOutcome outcome = screening.screen(items(1));

        assertThat(outcome.kind()).isEqualTo(ScreeningKind.AI_MODEL);
        assertThat(outcome.of("player-0")).isEqualTo(new ScreenScores(Map.of("harassment", 0.9)));
        verify(admitted).settle(new UsageUnit.ScreenedLines(1, 500, 1));
        verify(admitted).succeeded();
    }

    @Test
    void aCutOffAnswerIsChargedAndAnUnansweredCallIsNot() throws AiCallFailedException {
        UsageGuard.Admitted cutOff = aiModelAnswers(new Classification(Map.of(), AiFailureKind.TRUNCATED, new AiTokenUsage(400, 4096)));
        assertThat(screening.screen(items(1)).scores()).isEmpty();
        UsageUnit.ScreenedLines billed = new UsageUnit.ScreenedLines(1, 4496, 1);
        verify(cutOff).settle(billed);
        verify(cutOff).failed(AiFailureKind.TRUNCATED, billed);

        UsageGuard.Admitted unanswered = aiModelAnswers(new Classification(Map.of(), AiFailureKind.RATE_LIMITED, new AiTokenUsage(0, 0)));
        assertThat(screening.screen(items(1)).scores()).isEmpty();
        verify(unanswered, never()).settle(any());
        verify(unanswered).failed(eq(AiFailureKind.RATE_LIMITED), any());
    }

    @Test
    void theGuardModelChunkFitsItsAnswerBudget() {
        assertThat(ScreeningCall.maxItemsPerCall(ScreeningKind.GUARD_MODEL)).isPositive();
        assertThat(ScreeningCall.maxItemsPerCall(ScreeningKind.NONE)).isZero();
    }

    private void uses(ScreeningConnection connection, boolean local, boolean acknowledged) {
        when(settings.use()).thenReturn(Optional.of(new ScreeningUse(connection, local, acknowledged)));
    }

    private UsageGuard.Admitted aiModelAnswers(Classification answer) throws AiCallFailedException {
        uses(new ScreeningConnection(ScreeningKind.AI_MODEL, URI.create("https://model.example/v1"), "key", "cheap"), false, true);
        UsageGuard.Admitted admitted = mock(UsageGuard.Admitted.class);
        doReturn(new UsageGuard.Admission(admitted, null, false, null)).when(usage).admit(any());
        when(call.classify(any(), any(), any(), any())).thenReturn(answer);
        return admitted;
    }

    private static List<ScreenItem> items(int count) {
        List<ScreenItem> items = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            items.add(new ScreenItem("player-" + index, List.of("line " + index)));
        }
        return items;
    }

    private static UsageGuard.Admission granted() {
        return new UsageGuard.Admission(mock(UsageGuard.Admitted.class), null, false, null);
    }

    private static UsageGuard.Admission refused(AiFailureKind kind) {
        return new UsageGuard.Admission(null, kind, false, null);
    }
}
