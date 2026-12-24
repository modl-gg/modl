package gg.modl.backend.livemoderation.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.analysis.VoiceSegmentTrust;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.budget.DegradationLadder;
import gg.modl.backend.livemoderation.budget.LadderState;
import gg.modl.backend.livemoderation.episode.EpisodeTracker;
import gg.modl.backend.livemoderation.episode.LiveSignal;
import gg.modl.backend.livemoderation.episode.PendingFlags;
import gg.modl.backend.livemoderation.episode.RaidDetector;
import gg.modl.backend.livemoderation.episode.SignalSource;
import gg.modl.backend.livemoderation.escalate.LiveEscalator;
import gg.modl.backend.livemoderation.outcome.EpisodeDraft;
import gg.modl.backend.livemoderation.outcome.EpisodeWrite;
import gg.modl.backend.livemoderation.outcome.LiveAlerts;
import gg.modl.backend.livemoderation.outcome.LiveCalibration;
import gg.modl.backend.livemoderation.outcome.LiveOutcomeWriter;
import gg.modl.backend.livemoderation.outcome.ReadinessCalculator;
import gg.modl.backend.livemoderation.repository.EpisodeEvidence;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.livemoderation.settings.LiveChatMode;
import gg.modl.backend.livemoderation.settings.LiveEscalationPolicy;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveOutcomePolicy;
import gg.modl.backend.livemoderation.settings.LiveRaidPolicy;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument;
import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.livemoderation.settings.LiveVoicePolicy;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.AiPunishmentEligibility;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class VoiceEpisodeTest {
    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");
    private static final String TARGET = "4";
    private static final String SPEAKER = "00000000-0000-4000-8000-000000000001";
    private static final String CLIP = "clip-1";

    private final MutableClock clock = new MutableClock(NOW);
    private final LiveEscalationPool pool = mock(LiveEscalationPool.class);
    private final LiveEscalator escalator = mock(LiveEscalator.class);
    private final LiveOutcomeWriter writer = mock(LiveOutcomeWriter.class);
    private final LiveCalibration calibration = mock(LiveCalibration.class);
    private final LiveContextCapture contextCapture = mock(LiveContextCapture.class);
    private final RaidDetector raids = mock(RaidDetector.class);
    private final FlaggedSpeech flaggedSpeech = new FlaggedSpeech();
    private final PendingFlags pendingFlags = new PendingFlags();
    private final EpisodeTracker tracker = new EpisodeTracker();
    private EpisodeDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        LadderState healthy = LadderState.NORMAL;
        DegradationLadder ladder = mock(DegradationLadder.class);
        when(ladder.current(any())).thenReturn(healthy);
        when(calibration.fingerprint(any(), eq(EpisodeSource.VOICE))).thenReturn("voice-fingerprint");
        when(writer.record(any(), anyInt())).thenReturn(new EpisodeWrite(EpisodeWrite.Result.WRITTEN, "PLAYER-1", "E-1", null, true));
        InstanceContext instance = mock(InstanceContext.class);
        when(instance.instance()).thenReturn(TestServers.server("server", "owner@example.com"));
        dispatcher = new EpisodeDispatcher(new EpisodeHandler(new ServerChatWindow(), flaggedSpeech, pendingFlags, raids, ladder, escalator,
            writer, mock(LiveAlerts.class), calibration, mock(ReadinessCalculator.class), mock(AIModerationSettingsService.class),
            mock(AiPunishmentEligibility.class), mock(PunishmentTypeService.class), contextCapture, instance), pool, clock);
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
        when(writer.record(any(), anyInt())).thenReturn(new EpisodeWrite(EpisodeWrite.Result.TICKET_LIMIT, null, null, null, false));
        flag("you banana");

        dispatch(LiveVoiceMode.OBSERVE);

        assertThat(pendingFlags.of(TARGET)).isEqualTo(1);
        verifyNoInteractions(contextCapture);
    }

    private void flag(String text) {
        SpokenLine spoken = new SpokenLine(CLIP, SPEAKER, "key-1", 200, 700,
            new VoiceSegmentTrust(true, true, true, false, 0.05, false, false));
        WindowLine line = WindowLine.spoken("player-1", "Steve", text, NOW, spoken);
        flaggedSpeech.remember(CLIP, List.of(line));
        tracker.offer(new LiveSignal("player-1", SPEAKER, "Steve", "lobby", SignalSource.RULES, ScreeningKind.NONE, TARGET, null, 1.0,
            SignalSeverity.FLAG, line), NOW);
    }

    private void dispatch(LiveVoiceMode mode) {
        dispatcher.dispatchDue(tracker, new LiveModerationSettings(LiveChatMode.OFF, mode, 1L, LiveRuleDocument.DEFAULTS,
            LiveScreenPolicy.DEFAULTS, LiveEscalationPolicy.DEFAULTS, LiveOutcomePolicy.DEFAULTS, LiveRaidPolicy.DEFAULTS,
            LiveVoicePolicy.DEFAULTS), NOW.plusSeconds(60));
    }
}
