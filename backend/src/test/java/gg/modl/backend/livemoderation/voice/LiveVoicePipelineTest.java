package gg.modl.backend.livemoderation.voice;

import static gg.modl.backend.livemoderation.voice.LiveVoiceFixtures.SPEAKER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.episode.EpisodeCandidate;
import gg.modl.backend.livemoderation.episode.EpisodePacing;
import gg.modl.backend.livemoderation.episode.EpisodeTracker;
import gg.modl.backend.livemoderation.episode.LiveSignal;
import gg.modl.backend.livemoderation.episode.SignalSource;
import gg.modl.backend.livemoderation.ingest.EpisodeDispatcher;
import gg.modl.backend.livemoderation.ingest.FlaggedSpeech;
import gg.modl.backend.livemoderation.ingest.SpokenLine;
import gg.modl.backend.livemoderation.ingest.WindowLine;
import gg.modl.backend.livemoderation.outcome.LiveAlerts;
import gg.modl.backend.livemoderation.rules.LiveRuleCompiler;
import gg.modl.backend.livemoderation.screen.LiveScreening;
import gg.modl.backend.livemoderation.screen.ScreenOutcome;
import gg.modl.backend.livemoderation.screen.ScreenScores;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.livemoderation.settings.LiveVoiceScope;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.transcription.job.LiveSpeechTranscriber;
import gg.modl.backend.transcription.job.LiveTranscription;
import gg.modl.backend.voice.service.VoiceExemptionService;
import gg.modl.chat.rules.MatchMode;
import gg.modl.chat.rules.RuleAction;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LiveVoicePipelineTest {
    private static final LiveRuleDocument RULES = new LiveRuleDocument(
        List.of(new LiveRuleDocument.TermList("fruit", MatchMode.WHOLE_WORD, RuleAction.FLAG, "4", List.of("banana"))),
        List.of(), List.of(), null);
    private static final int MORE_SIGNALS_THAN_AN_EPISODE_HOLDS = 50;
    private static final EpisodePacing NO_COOLDOWN = new EpisodePacing(Duration.ZERO, playerId -> Set.of());
    private static final Speaker STEVE = new Speaker("player-1", SPEAKER, "Steve");

    private final MutableClock clock = new MutableClock(LiveVoiceFixtures.NOW);
    private final LiveModerationSettingsStore store = mock(LiveModerationSettingsStore.class);
    private final WatchedSpeakers speakers = mock(WatchedSpeakers.class);
    private final VoiceExemptionService exemptions = mock(VoiceExemptionService.class);
    private final SpeakerDirectory directory = mock(SpeakerDirectory.class);
    private final LiveSpeechTranscriber transcriber = mock(LiveSpeechTranscriber.class);
    private final LiveScreening screening = mock(LiveScreening.class);
    private final SegmentPromoter promoter = mock(SegmentPromoter.class);
    private final VoiceLogs logs = mock(VoiceLogs.class);
    private final EpisodeTracker tracker = new EpisodeTracker();
    private final EpisodeDispatcher dispatcher = mock(EpisodeDispatcher.class);
    private final LiveAlerts alerts = mock(LiveAlerts.class);
    private final LiveStats stats = new LiveStats(clock);
    private final LiveVoicePipeline pipeline = pipeline(tracker);

    @BeforeEach
    void setUp() {
        use(LiveVoiceMode.OBSERVE);
        when(speakers.mayBeHeard(SPEAKER)).thenReturn(true);
        when(directory.find(SPEAKER)).thenReturn(Optional.of(STEVE));
        when(screening.screen(any())).thenReturn(ScreenOutcome.RULES_ONLY);
        when(promoter.promote(any(), any(), any())).thenReturn(Optional.of("clip-1"));
        pipeline.tick();
    }

    @Test
    void aFlaggedSegmentBecomesAClipWhoseLineOpensAnEpisode() {
        hears("hello there", "you banana");

        pipeline.process(LiveVoiceFixtures.segment());

        verify(promoter).promote(any(), eq(STEVE), any());
        LiveSignal signal = dueSignal();
        assertThat(signal.outcomeTarget()).isEqualTo("4");
        assertThat(signal.line().text()).isEqualTo("you banana");
        SpokenLine spoken = signal.line().spoken();
        assertThat(spoken).isNotNull();
        assertThat(spoken.clipId()).isEqualTo("clip-1");
        assertThat(spoken.trust().fullTrustUpload()).isFalse();
        assertThat(spoken.trust().supportsAutomatedAction()).isFalse();
        assertThat(stats.lastHour(LiveStats.Counter.VOICE_TRANSCRIBED_MS)).isEqualTo(500);
        assertThat(stats.lastHour(LiveStats.Counter.VOICE_BILLED_SECONDS)).isEqualTo(1);
    }

    @Test
    void aTermAnywhereInALongLineOpensOneSignal() {
        String padding = "word ";
        List<String> lines = List.of(
            padding.repeat(120) + "banana",
            padding.repeat(102) + "banana" + " word".repeat(5),
            padding.repeat(80) + "banana" + " word".repeat(60),
            "a".repeat(600) + " banana",
            "\uD83D\uDE00".repeat(400) + " banana");
        for (String line : lines) {
            EpisodeTracker fresh = new EpisodeTracker();
            hears(line);

            pipeline(fresh).process(LiveVoiceFixtures.segment());

            List<EpisodeCandidate> due = fresh.due(LiveVoiceFixtures.NOW.plusSeconds(60), NO_COOLDOWN).opening();
            assertThat(due).hasSize(1);
            assertThat(due.getFirst().signals()).hasSize(1);
        }
    }

    @Test
    void unflaggedSpeechIsNeverKept() {
        hears("hello there");

        pipeline.process(LiveVoiceFixtures.segment());

        verifyNoInteractions(promoter);
        verify(logs).spoken(STEVE, List.of());
        assertThat(tracker.due(LiveVoiceFixtures.NOW.plusSeconds(60), NO_COOLDOWN).opening()).isEmpty();
    }

    @Test
    void measuringOnlyCounts() {
        use(LiveVoiceMode.MEASURE);
        pipeline.tick();
        hears("you banana");

        pipeline.process(LiveVoiceFixtures.segment());

        assertThat(stats.lastHour(LiveStats.Counter.FLAGS)).isEqualTo(1);
        verifyNoInteractions(promoter, logs);
        assertThat(tracker.due(LiveVoiceFixtures.NOW.plusSeconds(60), NO_COOLDOWN).opening()).isEmpty();
    }

    @Test
    void aFlagWhoseClipCouldNotBeKeptStillReachesTheTrackerAndTheVoiceLog() {
        when(promoter.promote(any(), any(), any())).thenReturn(Optional.empty());
        hears("you banana");

        pipeline.process(LiveVoiceFixtures.segment());

        SpokenLine spoken = dueSignal().line().spoken();
        assertThat(spoken).isNotNull();
        assertThat(spoken.kept()).isFalse();
        verify(logs).spoken(eq(STEVE), argThat(heard -> heard.size() == 1 && heard.getFirst().clipId() == null));
    }

    @Test
    void aFlagDuringThePlayersCooldownIsLoggedWithoutAClip() {
        hears("you banana");
        pipeline.process(LiveVoiceFixtures.segment());
        LiveSignal first = dueSignal();
        tracker.finished(STEVE.playerId(), LiveVoiceFixtures.NOW, first.severity(), true);

        pipeline.process(LiveVoiceFixtures.segment());

        verify(promoter).promote(any(), any(), any());
        verify(logs).spoken(eq(STEVE), argThat(heard -> heard.size() == 1 && heard.getFirst().clipId() == null));
        assertThat(stats.lastHour(LiveStats.Counter.FLAGS)).isEqualTo(2);
    }

    @Test
    void anOwedAlertDuringThePlayersCooldownStillKeepsItsClip() {
        hears("you banana");
        pipeline.process(LiveVoiceFixtures.segment());
        dueSignal();
        tracker.finished(STEVE.playerId(), LiveVoiceFixtures.NOW, 3, true);
        when(alerts.owed(any(), eq(STEVE.playerId()))).thenReturn(Set.of(LiveAlertKind.SELF_HARM));
        when(screening.screen(any())).thenReturn(new ScreenOutcome(ScreeningKind.MODERATION_API,
            Map.of(STEVE.playerId(), new ScreenScores(Map.of("harassment", 0.9, "self-harm/intent", 0.85)))));
        hears("I want to hurt myself");

        pipeline.process(LiveVoiceFixtures.segment());

        verify(promoter, times(2)).promote(any(), any(), any());
        verify(promoter, never()).discard(any());
    }

    @Test
    void theClipOfASegmentWhoseFlagsAreAllDroppedIsRemovedAndNotLogged() {
        when(promoter.promote(any(), any(), any())).thenAnswer(promoted -> {
            fillPendingEpisode();
            return Optional.of("clip-1");
        });
        hears("you banana");

        pipeline.process(LiveVoiceFixtures.segment());

        verify(promoter).discard(List.of("clip-1"));
        verify(logs).spoken(eq(STEVE), argThat(heard -> heard.size() == 1 && heard.getFirst().clipId() == null));
    }

    @Test
    void aSpeakerWhoIsNoLongerWatchedOrIsNowExemptIsNeverTranscribed() {
        when(speakers.mayBeHeard(SPEAKER)).thenReturn(false);
        pipeline.process(LiveVoiceFixtures.segment());
        when(speakers.mayBeHeard(SPEAKER)).thenReturn(true);
        when(exemptions.exempt(SPEAKER)).thenReturn(true);
        pipeline.process(LiveVoiceFixtures.segment());

        verifyNoInteractions(transcriber);
        assertThat(stats.lastHour(LiveStats.Counter.DROPPED_SEGMENTS)).isEqualTo(2);
    }

    @Test
    void aSegmentWithoutATranscriptIsDroppedAndCounted() {
        when(transcriber.transcribe(any())).thenReturn(Optional.empty());

        pipeline.process(LiveVoiceFixtures.segment());

        verifyNoInteractions(promoter, logs);
        assertThat(stats.lastHour(LiveStats.Counter.DROPPED_SEGMENTS)).isEqualTo(1);
    }

    @Test
    void dueEpisodesAreDispatchedOnlyWhileEpisodesAreOpened() {
        verify(dispatcher).dispatchDue(eq(tracker), any(), any());
        use(LiveVoiceMode.MEASURE);
        pipeline.tick();

        verify(dispatcher, times(2)).abandon(tracker);

        verifyNoMoreInteractions(dispatcher);
    }

    private LiveVoicePipeline pipeline(EpisodeTracker episodes) {
        return new LiveVoicePipeline(store, speakers, exemptions, directory, transcriber,
            new SpeechScreen(new LiveRuleCompiler(), screening, clock), promoter, new SpeechContext(), logs, new FlaggedSpeech(),
            episodes, dispatcher, alerts, stats, clock);
    }

    private void fillPendingEpisode() {
        LiveSignal signal = new LiveSignal(STEVE.playerId(), STEVE.minecraftUuid(), STEVE.username(), "lobby", SignalSource.RULES,
            ScreeningKind.NONE, "4", null, 1.0, 1, new WindowLine(1, STEVE.playerId(), STEVE.username(), "banana", LiveVoiceFixtures.NOW));
        tracker.offer(Collections.nCopies(MORE_SIGNALS_THAN_AN_EPISODE_HOLDS, signal), LiveVoiceFixtures.NOW);
    }

    private LiveSignal dueSignal() {
        List<EpisodeCandidate> due = tracker.due(LiveVoiceFixtures.NOW.plusSeconds(60), NO_COOLDOWN).opening();
        assertThat(due).hasSize(1);
        return due.getFirst().signals().getFirst();
    }

    private void use(LiveVoiceMode mode) {
        when(store.current()).thenReturn(LiveVoiceFixtures.settings(mode, LiveVoiceScope.WATCHED, RULES));
    }

    private void hears(String... lines) {
        when(transcriber.transcribe(any())).thenReturn(Optional.of(new LiveTranscription(LiveVoiceFixtures.transcript(lines), 1)));
    }
}
