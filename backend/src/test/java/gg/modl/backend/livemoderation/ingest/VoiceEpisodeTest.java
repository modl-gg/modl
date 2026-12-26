package gg.modl.backend.livemoderation.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.analysis.ModerationVerdict;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.analysis.VoiceSegmentTrust;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.budget.DegradationLadder;
import gg.modl.backend.livemoderation.budget.LadderState;
import gg.modl.backend.livemoderation.episode.EpisodePacing;
import gg.modl.backend.livemoderation.episode.EpisodeTracker;
import gg.modl.backend.livemoderation.episode.LiveSignal;
import gg.modl.backend.livemoderation.episode.PendingFlags;
import gg.modl.backend.livemoderation.episode.RaidDetector;
import gg.modl.backend.livemoderation.episode.SignalSource;
import gg.modl.backend.livemoderation.escalate.LiveEscalator;
import gg.modl.backend.livemoderation.escalate.LiveVerdict;
import gg.modl.backend.livemoderation.outcome.EpisodeDraft;
import gg.modl.backend.livemoderation.outcome.EpisodeWrite;
import gg.modl.backend.livemoderation.outcome.LiveAlerts;
import gg.modl.backend.livemoderation.outcome.LiveCalibration;
import gg.modl.backend.livemoderation.outcome.LiveOutcomeWriter;
import gg.modl.backend.livemoderation.outcome.ReadinessCalculator;
import gg.modl.backend.livemoderation.repository.EpisodeEvidence;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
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
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.AiPunishmentEligibility;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class VoiceEpisodeTest {
    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");
    private static final String TARGET = "4";
    private static final String SPEAKER = "00000000-0000-4000-8000-000000000001";
    private static final String CLIP = "clip-1";

    private final MutableClock clock = new MutableClock(NOW);
    private final LiveModerationSettingsStore store = mock(LiveModerationSettingsStore.class);
    private final DegradationLadder ladder = mock(DegradationLadder.class);
    private final LiveEscalationPool pool = mock(LiveEscalationPool.class);
    private final LiveEscalator escalator = mock(LiveEscalator.class);
    private final LiveOutcomeWriter writer = mock(LiveOutcomeWriter.class);
    private final LiveCalibration calibration = mock(LiveCalibration.class);
    private final LiveAlerts alerts = mock(LiveAlerts.class);
    private final KeptClips clips = mock(KeptClips.class);
    private final LiveContextCapture contextCapture = mock(LiveContextCapture.class);
    private final RaidDetector raids = mock(RaidDetector.class);
    private final FlaggedSpeech flaggedSpeech = new FlaggedSpeech();
    private final PendingFlags pendingFlags = new PendingFlags(clock);
    private final EpisodeTracker tracker = new EpisodeTracker();
    private EpisodeDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        when(ladder.current(any())).thenReturn(LadderState.NORMAL);
        when(calibration.fingerprint(any(), eq(EpisodeSource.VOICE))).thenReturn("voice-fingerprint");
        when(writer.record(any(), anyInt())).thenReturn(new EpisodeWrite(EpisodeWrite.Result.WRITTEN, "PLAYER-1", "E-1", null));
        InstanceContext instance = mock(InstanceContext.class);
        when(instance.instance()).thenReturn(TestServers.server("server", "owner@example.com"));
        dispatcher = new EpisodeDispatcher(new EpisodeHandler(store, new ServerChatWindow(), flaggedSpeech, pendingFlags, raids, ladder,
            escalator, writer, alerts, calibration, mock(ReadinessCalculator.class), mock(AIModerationSettingsService.class),
            mock(AiPunishmentEligibility.class), mock(PunishmentTypeService.class), contextCapture, instance), pool, alerts, clips, clock);
    }

    @Test
    void aVoiceEpisodeQuotesItsClipByReferenceAndNeverActs() {
        flag("you banana");

        dispatch(LiveVoiceMode.OBSERVE);

        ArgumentCaptor<EpisodeDraft> draft = ArgumentCaptor.forClass(EpisodeDraft.class);
        verify(writer).record(draft.capture(), anyInt());
        assertThat(draft.getValue().source()).isEqualTo(EpisodeSource.VOICE);
        assertThat(draft.getValue().outcomeTarget()).isEqualTo(TARGET);
        assertThat(draft.getValue().act()).isNull();
        assertThat(draft.getValue().fingerprint()).isEqualTo("voice-fingerprint");
        EpisodeEvidence line = draft.getValue().evidence().getFirst();
        assertThat(line.text()).isEmpty();
        assertThat(line.spoken()).isEqualTo(new EpisodeEvidence.SpokenQuote(CLIP, SPEAKER, "key-1"));
        verify(contextCapture).request(SPEAKER, "PLAYER-1");
        verifyNoInteractions(raids);
    }

    @Test
    void measuringOpensNoVoiceEpisode() {
        flag("you banana");

        dispatch(LiveVoiceMode.MEASURE);

        verify(writer, never()).record(any(), anyInt());
        verifyNoInteractions(contextCapture);
    }

    @Test
    void noContextIsCapturedWhenTheTicketLimitIsReached() {
        when(writer.record(any(), anyInt())).thenReturn(new EpisodeWrite(EpisodeWrite.Result.TICKET_LIMIT, null, null, null));
        flag("you banana");

        dispatch(LiveVoiceMode.OBSERVE);

        assertThat(pendingFlags.of(TARGET)).isEqualTo(1);
        verifyNoInteractions(contextCapture);
    }

    @Test
    void aPriorityAlertIsSentAndTheFlagCountedWhenNoClipWasKept() {
        WindowLine unkept = spoken(null, "key-1", "I want to hurt myself", 0);
        tracker.offer(List.of(selfHarm(unkept)), NOW);

        dispatch(LiveVoiceMode.OBSERVE);

        verify(alerts).priority(LiveAlertKind.SELF_HARM, "player-1", "Steve", "lobby", null);
        assertThat(pendingFlags.of("self-harm/intent")).isEqualTo(1);
        verify(writer, never()).record(any(), anyInt());
        verifyNoInteractions(contextCapture);
    }

    @Test
    void anEpisodeQuotesOnlyTheLinesWhoseClipWasKept() {
        offer(spoken(null, "key-0", "first banana", 0));
        offer(spoken(CLIP, "key-1", "second banana", 5));

        dispatch(LiveVoiceMode.OBSERVE);

        assertThat(quotedKeys()).containsExactly("key-1");
    }

    @Test
    void aFlaggedLineIsQuotedEvenWhenTheContextHoldsOnlyALaterLine() {
        WindowLine flagged = spoken(CLIP, "key-1", "you banana", 0);
        flaggedSpeech.remember(CLIP, List.of(flagged, spoken(CLIP, "key-2", "anyway let's go", 1)));
        offer(flagged);

        dispatch(LiveVoiceMode.OBSERVE, 1);

        assertThat(quotedKeys()).containsExactly("key-1", "key-2");
    }

    @Test
    void everyFlaggedClipIsQuotedWhenThereAreMoreThanTheContextHolds() {
        WindowLine first = spoken(CLIP, "key-1", "you banana", 0);
        WindowLine second = spoken("clip-2", "key-2", "another banana", 5);
        flaggedSpeech.remember(CLIP, List.of(first));
        flaggedSpeech.remember("clip-2", List.of(second));
        offer(first);
        offer(second);

        dispatch(LiveVoiceMode.OBSERVE, 1);

        assertThat(quotedKeys()).containsExactly("key-1", "key-2");
    }

    @Test
    void aFlaggedLineIsQuotedAfterItsClipLeftTheRememberedSpeech() {
        offer(spoken(CLIP, "key-1", "you banana", 0));

        dispatch(LiveVoiceMode.OBSERVE);

        assertThat(quotedKeys()).containsExactly("key-1");
    }

    @Test
    void anOwedAlertInsideTheCooldownOfASevereEpisodeStillAlertsWithItsTicketAndClip() {
        finishSevereEpisode();
        when(alerts.owed(any(), eq("player-1"))).thenReturn(Set.of(LiveAlertKind.SELF_HARM));
        tracker.offer(List.of(selfHarm(spoken("clip-2", "key-2", "I want to hurt myself", 25))), NOW.plusSeconds(25));

        dispatch(LiveVoiceMode.OBSERVE);

        verify(alerts).priority(LiveAlertKind.SELF_HARM, "player-1", "Steve", "lobby", "PLAYER-1");
        assertThat(quotedKeys()).containsExactly("key-2");
        verifyNoInteractions(clips);
    }

    @Test
    void theClipOfAFindingTheCooldownHoldsBackIsRemoved() {
        finishSevereEpisode();
        tracker.offer(List.of(selfHarm(spoken("clip-2", "key-2", "I want to hurt myself", 25))), NOW.plusSeconds(25));

        dispatch(LiveVoiceMode.OBSERVE);

        verify(clips).discard(List.of("clip-2"));
        verify(writer, never()).record(any(), anyInt());
        verify(alerts, never()).priority(any(), any(), any(), any(), any());
    }

    @Test
    void theClipsOfAbandonedFindingsAreRemoved() {
        flag("you banana");

        dispatcher.abandon(tracker);

        verify(clips).discard(List.of(CLIP));
    }

    @Test
    void aPriorityAlertIsSentWhenTheEpisodeCannotBeRecorded() {
        when(writer.record(any(), anyInt())).thenThrow(new IllegalStateException("unavailable"));
        tracker.offer(List.of(selfHarm(spoken(CLIP, "key-1", "I want to hurt myself", 0))), NOW);

        dispatch(LiveVoiceMode.OBSERVE);

        verify(alerts, atLeastOnce()).priority(LiveAlertKind.SELF_HARM, "player-1", "Steve", "lobby", null);
        verify(clips).discard(List.of(CLIP));
    }

    @Test
    void theClipOfAWrittenEpisodeIsKept() {
        flag("you banana");

        dispatch(LiveVoiceMode.OBSERVE);

        verify(writer).record(any(), anyInt());
        verifyNoInteractions(clips);
    }

    @Test
    void theClipIsRemovedWhenTheModelClearsTheFinding() {
        flag("you banana");

        escalateWith(LiveVoiceMode.OBSERVE, Optional.of(noViolation()));

        verify(writer, never()).record(any(), anyInt());
        verify(clips).discard(List.of(CLIP));
    }

    @Test
    void theClipIsRemovedWhenNobodyJudgedTheFinding() {
        WindowLine line = spoken(CLIP, "key-1", "you are awful", 0);
        tracker.offer(List.of(new LiveSignal("player-1", SPEAKER, "Steve", "lobby", SignalSource.SCREENING, ScreeningKind.GUARD_MODEL, null,
            "harassment", 0.99, SignalSeverity.SCREENED, line)), NOW);

        escalateWith(LiveVoiceMode.OBSERVE, Optional.empty());

        verify(writer, never()).record(any(), anyInt());
        verify(clips).discard(List.of(CLIP));
        assertThat(pendingFlags.of("harassment")).isEqualTo(1);
    }

    @Test
    void theClipIsRemovedWhenALimitRefusesTheEpisode() {
        for (EpisodeWrite.Result refusal : List.of(EpisodeWrite.Result.TICKET_LIMIT, EpisodeWrite.Result.EPISODE_LIMIT)) {
            clearInvocations(clips);
            tracker.clear();
            when(writer.record(any(), anyInt())).thenReturn(EpisodeWrite.refused(refusal));
            flag("you banana");

            dispatch(LiveVoiceMode.OBSERVE);

            verify(clips).discard(List.of(CLIP));
        }
    }

    @Test
    void theClipIsRemovedWhenTheBudgetIsUsedUp() {
        when(ladder.current(any())).thenReturn(LadderState.PAUSED);
        flag("you banana");

        dispatch(LiveVoiceMode.OBSERVE);

        verify(writer, never()).record(any(), anyInt());
        verify(clips).discard(List.of(CLIP));
        assertThat(pendingFlags.of(TARGET)).isEqualTo(1);
    }

    @Test
    void voiceModerationTurnedOffWhileTheCallRunsStillSendsTheAlertButRecordsNothing() {
        tracker.offer(List.of(selfHarm(spoken(CLIP, "key-1", "I want to hurt myself", 0))), NOW);

        escalateWith(LiveVoiceMode.OFF, Optional.empty());

        verify(alerts).priority(LiveAlertKind.SELF_HARM, "player-1", "Steve", "lobby", null);
        verify(writer, never()).record(any(), anyInt());
        verify(clips).discard(List.of(CLIP));
    }

    private List<String> quotedKeys() {
        ArgumentCaptor<EpisodeDraft> draft = ArgumentCaptor.forClass(EpisodeDraft.class);
        verify(writer).record(draft.capture(), anyInt());
        return draft.getValue().evidence().stream()
            .map(EpisodeEvidence::spoken)
            .map(EpisodeEvidence.SpokenQuote::lineKey)
            .toList();
    }

    private void flag(String text) {
        WindowLine line = spoken(CLIP, "key-1", text, 0);
        flaggedSpeech.remember(CLIP, List.of(line));
        offer(line);
    }

    private void offer(WindowLine line) {
        tracker.offer(List.of(new LiveSignal("player-1", SPEAKER, "Steve", "lobby", SignalSource.RULES, ScreeningKind.NONE, TARGET, null, 1.0,
            SignalSeverity.FLAG, line)), NOW);
    }

    private void finishSevereEpisode() {
        flag("you banana");
        tracker.due(NOW.plusSeconds(20), new EpisodePacing(Duration.ZERO, playerId -> Set.of()));
        tracker.finished("player-1", NOW.plusSeconds(20), LadderState.SEVERE, true);
    }

    private static LiveSignal selfHarm(WindowLine line) {
        return new LiveSignal("player-1", SPEAKER, "Steve", "lobby", SignalSource.SCREENING, ScreeningKind.MODERATION_API, null,
            "self-harm/intent", 0.99, SignalSeverity.SCREENED, line);
    }

    private static WindowLine spoken(@Nullable String clipId, String lineKey, String text, int secondsLater) {
        return WindowLine.spoken("player-1", "Steve", text, NOW.plusSeconds(secondsLater), new SpokenLine(clipId, SPEAKER, lineKey, 200, 700,
            new VoiceSegmentTrust(true, true, true, false, 0.05, false, false)));
    }

    private void dispatch(LiveVoiceMode mode) {
        dispatch(mode, LiveEscalationPolicy.DEFAULTS.contextLines());
    }

    private void dispatch(LiveVoiceMode mode, int contextLines) {
        LiveEscalationPolicy escalation = new LiveEscalationPolicy(false, LiveUsageLimits.DEFAULTS, contextLines,
            LiveEscalationPolicy.DEFAULTS.contextSeconds());
        LiveModerationSettings settings = settings(mode, escalation);
        when(store.current()).thenReturn(settings);
        dispatcher.dispatchDue(tracker, settings, NOW.plusSeconds(60));
    }

    private void escalateWith(LiveVoiceMode modeAfterTheCall, Optional<LiveVerdict> verdict) {
        LiveEscalationPolicy escalation = new LiveEscalationPolicy(true, LiveUsageLimits.DEFAULTS,
            LiveEscalationPolicy.DEFAULTS.contextLines(), LiveEscalationPolicy.DEFAULTS.contextSeconds());
        LiveModerationSettings settings = settings(LiveVoiceMode.OBSERVE, escalation);
        when(store.current()).thenReturn(settings);
        when(escalator.available()).thenReturn(true);
        when(escalator.awaitReports()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenAnswer(call -> {
            when(store.current()).thenReturn(settings(modeAfterTheCall, escalation));
            return List.of(verdict);
        });
        when(pool.submit(anyInt(), any())).thenAnswer(call -> {
            call.<Runnable>getArgument(1).run();
            return true;
        });
        dispatcher.dispatchDue(tracker, settings, NOW.plusSeconds(60));
    }

    private static LiveModerationSettings settings(LiveVoiceMode mode, LiveEscalationPolicy escalation) {
        return new LiveModerationSettings(LiveChatMode.OFF, mode, 1L, LiveRuleDocument.DEFAULTS, LiveScreenPolicy.DEFAULTS, escalation,
            LiveOutcomePolicy.DEFAULTS, LiveRaidPolicy.DEFAULTS, LiveVoicePolicy.DEFAULTS);
    }

    private static LiveVerdict noViolation() {
        AIAnalysisResult result = AIAnalysisResult.builder().analysis("banter").createdAt(NOW).confidence(0.9).build();
        ReportEvidence evidence = new ReportEvidence(List.of());
        return new LiveVerdict(new ModerationVerdict(result, List.of(), evidence), evidence);
    }
}
