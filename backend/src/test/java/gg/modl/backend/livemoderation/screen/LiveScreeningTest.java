package gg.modl.backend.livemoderation.screen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.CapabilityEnvironment;
import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.model.AiConnectionState;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.screening.protocol.ScreeningCall;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningConnectionState;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.screening.settings.ScreeningSettings;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import gg.modl.backend.screening.settings.ScreeningSettingsView;
import gg.modl.backend.screening.usage.ScreeningUsage;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgement;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.support.MutableClock;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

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
        when(settings.state()).thenReturn(new ScreeningConnectionState(AiConnectionState.Readiness.READY, ScreeningKind.MODERATION_API,
            Optional.of(MODERATION), CapabilityEnvironment.Managed.NONE));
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
        when(settings.state()).thenReturn(new ScreeningConnectionState(AiConnectionState.Readiness.READY, ScreeningKind.MODERATION_API,
            Optional.of(moved), CapabilityEnvironment.Managed.NONE));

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
    void aDailyRefusalStopsTheWindowAndMarksItLimited() throws AiCallFailedException {
        when(usage.admit(any())).thenReturn(granted(), refused(AiFailureKind.DAILY_BUDGET));

        ScreenOutcome outcome = screening.screen(items(100));

        assertThat(outcome.limited()).isTrue();
        assertThat(outcome.scores()).hasSize(ScreeningCall.maxItemsPerCall(ScreeningKind.MODERATION_API));
        verify(call, times(1)).moderate(any(), anyList(), any());
        verify(notices).screeningLimited(any());
    }

    @Test
    void aRateRefusalStopsTheWindowWithoutMarkingItLimited() throws AiCallFailedException {
        when(usage.admit(any())).thenReturn(refused(AiFailureKind.RATE_LIMITED));

        ScreenOutcome outcome = screening.screen(items(5));

        assertThat(outcome.limited()).isFalse();
        assertThat(outcome.scores()).isEmpty();
        verify(call, never()).moderate(any(), anyList(), any());
    }

    @Test
    void aPublicGuardModelIsNotUsedUntilItsWarningIsAccepted() throws AiCallFailedException {
        ScreeningConnection guard = new ScreeningConnection(ScreeningKind.GUARD_MODEL, URI.create("https://guard.example/v1"), null, "guard");
        when(settings.state()).thenReturn(new ScreeningConnectionState(AiConnectionState.Readiness.READY, ScreeningKind.GUARD_MODEL,
            Optional.of(guard), CapabilityEnvironment.Managed.NONE));
        ScreeningSettingsView view = mock(ScreeningSettingsView.class);
        when(view.resolvedScope()).thenReturn(AiResolvedScope.PUBLIC);
        when(settings.view()).thenReturn(view);
        when(settings.settings()).thenReturn(ScreeningSettings.EMPTY);

        assertThat(screening.acknowledgementMissing()).isTrue();
        assertThat(screening.activeKind()).isEqualTo(ScreeningKind.NONE);
        assertThat(screening.screen(items(1)).scores()).isEmpty();
        verify(call, never()).guard(any(), any(), any(), any());

        when(settings.settings()).thenReturn(ScreeningSettings.EMPTY.withAcknowledgements(new ProcessingAcknowledgements(List.of(
            new ProcessingAcknowledgement(AcknowledgementKind.PUBLIC_SCREENING, AcknowledgementKind.PUBLIC_SCREENING.textRevision(),
                "Owner", 1L, "guard.example")))));

        assertThat(screening.acknowledgementMissing()).isFalse();
        assertThat(screening.activeKind()).isEqualTo(ScreeningKind.GUARD_MODEL);
    }

    @Test
    void theGuardModelChunkFitsItsAnswerBudget() {
        assertThat(ScreeningCall.maxItemsPerCall(ScreeningKind.GUARD_MODEL)).isPositive();
        assertThat(ScreeningCall.maxItemsPerCall(ScreeningKind.NONE)).isZero();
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
