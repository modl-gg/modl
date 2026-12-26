package gg.modl.backend.livemoderation.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.analysis.ChatLineEvidence;
import gg.modl.backend.ai.analysis.ModerationVerdict;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.analysis.SpeakerHandles;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.budget.DegradationLadder;
import gg.modl.backend.livemoderation.budget.LiveUsage;
import gg.modl.backend.livemoderation.episode.EpisodeTracker;
import gg.modl.backend.livemoderation.episode.PendingFlags;
import gg.modl.backend.livemoderation.episode.RaidDetector;
import gg.modl.backend.livemoderation.escalate.LiveEscalator;
import gg.modl.backend.livemoderation.escalate.LiveVerdict;
import gg.modl.backend.livemoderation.outcome.EpisodeDraft;
import gg.modl.backend.livemoderation.outcome.EpisodeWrite;
import gg.modl.backend.livemoderation.outcome.LiveAlerts;
import gg.modl.backend.livemoderation.outcome.LiveCalibration;
import gg.modl.backend.livemoderation.outcome.LiveOutcomeWriter;
import gg.modl.backend.livemoderation.outcome.Readiness;
import gg.modl.backend.livemoderation.outcome.ReadinessCalculator;
import gg.modl.backend.livemoderation.rules.LiveRuleCompiler;
import gg.modl.backend.livemoderation.screen.LiveScreening;
import gg.modl.backend.livemoderation.screen.ScreenItem;
import gg.modl.backend.livemoderation.screen.ScreenOutcome;
import gg.modl.backend.livemoderation.screen.ScreenScores;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveChatMode;
import gg.modl.backend.livemoderation.settings.LiveEscalationPolicy;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveOutcomeMode;
import gg.modl.backend.livemoderation.settings.LiveOutcomePolicy;
import gg.modl.backend.livemoderation.settings.LiveRaidPolicy;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument;
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.livemoderation.settings.LiveVoicePolicy;
import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import gg.modl.backend.player.service.StoredChatLine;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.server.connection.OnlinePlayerCount;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.AiPunishmentEligibility;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.chat.rules.MatchMode;
import gg.modl.chat.rules.RuleAction;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class LivePipelineTest {
    private static final Instant START = Instant.parse("2026-12-01T12:00:00Z");
    private static final String MUTE_TARGET = "4";
    private static final List<LiveOutcomePolicy.OutcomeRule> ACTING_RULE =
        List.of(new LiveOutcomePolicy.OutcomeRule(MUTE_TARGET, LiveOutcomeMode.ACT, 15));
    private static final LiveRuleDocument RULES = new LiveRuleDocument(
        List.of(new LiveRuleDocument.TermList("slurs", MatchMode.WHOLE_WORD, RuleAction.FLAG, MUTE_TARGET, List.of("bad"))),
        List.of(), List.of(), null);

    private final MutableClock clock = new MutableClock(START);
    private final LiveModerationSettingsStore store = mock(LiveModerationSettingsStore.class);
    private final LiveScreening screening = mock(LiveScreening.class);
    private final LiveUsage usage = mock(LiveUsage.class);
    private final DegradationLadder ladder = new DegradationLadder(usage, mock(LiveModerationNotices.class));
    private final LiveEscalationPool pool = mock(LiveEscalationPool.class);
    private final LiveScreeningPool screeningPool = mock(LiveScreeningPool.class);
    private final LiveEscalator escalator = mock(LiveEscalator.class);
    private final LiveOutcomeWriter writer = mock(LiveOutcomeWriter.class);
    private final LiveAlerts alerts = mock(LiveAlerts.class);
    private final LiveCalibration calibration = mock(LiveCalibration.class);
    private final ReadinessCalculator readiness = mock(ReadinessCalculator.class);
    private final AIModerationSettingsService aiSettings = mock(AIModerationSettingsService.class);
    private final AiPunishmentEligibility eligibility = mock(AiPunishmentEligibility.class);
    private final PunishmentTypeService punishmentTypes = mock(PunishmentTypeService.class);
    private final OnlinePlayerCount onlinePlayers = mock(OnlinePlayerCount.class);
    private final InstanceContext instance = mock(InstanceContext.class);
    private final LiveContextCapture contextCapture = mock(LiveContextCapture.class);
    private final PendingFlags pendingFlags = new PendingFlags(clock);
    private final ServerChatWindow window = new ServerChatWindow();
    private final LiveStats stats = new LiveStats(clock);
    private LivePipeline pipeline;
    private long chatLogId;

    @BeforeEach
    void setUp() {
        RaidDetector raids = new RaidDetector();
        EpisodeHandler episodes = new EpisodeHandler(store, window, new FlaggedSpeech(), pendingFlags, raids, ladder, escalator, writer,
            alerts, calibration, readiness, aiSettings, eligibility, punishmentTypes, contextCapture, instance);
        when(escalator.awaitReports()).thenReturn(true);
        pipeline = new LivePipeline(store, new LiveRuleCompiler(), window, screening, new EpisodeTracker(), raids,
            new EpisodeDispatcher(episodes, pool, alerts, mock(KeptClips.class), clock), screeningPool, alerts, onlinePlayers, stats, clock);
        when(pool.submit(anyInt(), any())).thenAnswer(call -> {
            call.<Runnable>getArgument(1).run();
            return true;
        });
        when(screeningPool.submit(any())).thenAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return true;
        });
        useShare(0.0);
        when(screening.screen(any())).thenReturn(ScreenOutcome.RULES_ONLY);
        when(calibration.fingerprint(any(), any())).thenReturn("fingerprint");
        when(instance.instance()).thenReturn(TestServers.server("server", "owner@example.com"));
        when(onlinePlayers.on(anyString())).thenReturn(100);
        when(writer.record(any(), anyInt())).thenReturn(new EpisodeWrite(EpisodeWrite.Result.WRITTEN, "CHAT-1", "E-1", null));
        AIModerationSettings ai = mock(AIModerationSettings.class);
        when(aiSettings.getAIModerationSettings(any())).thenReturn(ai);
        when(eligibility.accepts(any(), any(), anyInt(), any())).thenReturn(true);
        PunishmentType mute = mock(PunishmentType.class);
        when(mute.producesMutes()).thenReturn(true);
        when(punishmentTypes.getPunishmentTypeByOrdinal(any(), eq(4))).thenReturn(Optional.of(mute));
        when(readiness.of(anyString(), anyString())).thenReturn(Readiness.of(MUTE_TARGET, 60, 60));
    }

    @Test
    void aGuardModelHitNeverTicketsWithoutTheLiveModel() {
        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        when(screening.screen(any())).thenReturn(screened(ScreeningKind.GUARD_MODEL, 1.0));

        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();
        settle();

        verify(writer, never()).record(any(), anyInt());
        assertThat(pendingFlags.of("harassment")).isEqualTo(1);
    }

    @Test
    void aScreeningHitWithoutADirectTargetIsCountedWhenTheLiveModelIsUnavailable() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        when(escalator.available()).thenReturn(false);
        when(screening.screen(any())).thenReturn(screened(ScreeningKind.GUARD_MODEL, 1.0));

        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();
        settle();

        verify(writer, never()).record(any(), anyInt());
        verify(escalator, never()).escalate(any(), any(), any());
        assertThat(pendingFlags.of("harassment")).isEqualTo(1);
    }

    @Test
    void anEscalationWithoutAVerdictCountsAScreeningHit() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenReturn(List.of(Optional.empty()));
        when(screening.screen(any())).thenReturn(screened(ScreeningKind.GUARD_MODEL, 1.0));

        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();
        settle();

        verify(writer, never()).record(any(), anyInt());
        assertThat(pendingFlags.of("harassment")).isEqualTo(1);
    }

    @Test
    void measureCountsButNeverTicketsOrEscalates() {
        use(settings(LiveChatMode.MEASURE, true, List.of()));
        when(escalator.available()).thenReturn(true);

        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        verify(writer, never()).record(any(), anyInt());
        verify(escalator, never()).escalate(any(), any(), any());
        verify(pool, never()).submit(anyInt(), any());
    }

    @Test
    void aLineSeenInMeasureOpensNoEpisodeAfterTheModeTurnsToObserve() {
        use(settings(LiveChatMode.MEASURE, true, List.of()));
        when(escalator.available()).thenReturn(true);
        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        pipeline.tick();

        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        settle();

        verify(writer, never()).record(any(), anyInt());
        verify(escalator, never()).escalate(any(), any(), any());
    }

    @Test
    void aScreeningOfMeasureLinesThatFinishesAfterTheModeTurnsToObserveOpensNoEpisode() {
        use(settings(LiveChatMode.MEASURE, false, List.of()));
        when(onlinePlayers.on("lobby")).thenReturn(1);
        when(screening.screen(any())).thenReturn(screened(ScreeningKind.MODERATION_API, 0.99));
        List<Runnable> submitted = new ArrayList<>();
        doAnswer(call -> submitted.add(call.getArgument(0))).when(screeningPool).submit(any());
        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();

        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        submitted.forEach(Runnable::run);
        pipeline.tick();
        settle();

        verify(writer, never()).record(any(), anyInt());
        verify(alerts, never()).raid(anyString(), anyInt());
    }

    @Test
    void screeningHitsInMeasureNeverFeedTheRaidDetector() {
        use(settings(LiveChatMode.MEASURE, false, List.of()));
        when(onlinePlayers.on("lobby")).thenReturn(5);
        Map<String, ScreenScores> scores = new HashMap<>();
        for (int player = 1; player <= 5; player++) {
            scores.put("p" + player + "#1", new ScreenScores(Map.of("harassment", 0.99)));
        }
        when(screening.screen(any())).thenReturn(new ScreenOutcome(ScreeningKind.MODERATION_API, scores));

        for (int player = 1; player <= 5; player++) {
            pipeline.accept(line("p" + player, "Player" + player, "lobby", "you are awful", List.of()));
        }
        settle();
        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        settle();

        verify(alerts, never()).raid(anyString(), anyInt());
        verify(writer, never()).record(any(), anyInt());
    }

    @Test
    void observeTicketsButNeverActs() {
        use(settings(LiveChatMode.OBSERVE, true, List.of(new LiveOutcomePolicy.OutcomeRule(MUTE_TARGET, LiveOutcomeMode.ACT, 15))));
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenReturn(List.of(Optional.of(verdict(0.99, true))));

        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        ArgumentCaptor<EpisodeDraft> draft = ArgumentCaptor.forClass(EpisodeDraft.class);
        verify(writer).record(draft.capture(), anyInt());
        assertThat(draft.getValue().act()).isNull();
    }

    @Test
    void actNeverMutesBeforeTheOutcomeIsReady() {
        use(settings(LiveChatMode.ACT, true, List.of(new LiveOutcomePolicy.OutcomeRule(MUTE_TARGET, LiveOutcomeMode.ACT, 15))));
        when(readiness.of(anyString(), anyString())).thenReturn(Readiness.of(MUTE_TARGET, 10, 10));
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenReturn(List.of(Optional.of(verdict(0.99, true))));

        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        ArgumentCaptor<EpisodeDraft> draft = ArgumentCaptor.forClass(EpisodeDraft.class);
        verify(writer).record(draft.capture(), anyInt());
        assertThat(draft.getValue().act()).isNull();
    }

    @Test
    void atSeventyPercentOfTheBudgetOnlySevereEpisodesEscalate() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        useShare(0.7);
        when(escalator.available()).thenReturn(true);

        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        verify(escalator, never()).escalate(any(), any(), any());
        ArgumentCaptor<EpisodeDraft> draft = ArgumentCaptor.forClass(EpisodeDraft.class);
        verify(writer).record(draft.capture(), anyInt());
        assertThat(draft.getValue().outcomeTarget()).isEqualTo(MUTE_TARGET);
    }

    @Test
    void atSeventyPercentOfTheBudgetASevereEpisodeStillEscalates() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        useShare(0.7);
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenReturn(List.of(Optional.empty()));
        when(screening.screen(any())).thenReturn(screened(ScreeningKind.MODERATION_API, 0.99));

        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();
        settle();

        verify(escalator).escalate(any(), any(), any());
    }

    @Test
    void atNinetyPercentOfTheBudgetNothingEscalatesButDirectTargetsTicket() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        useShare(0.9);
        when(escalator.available()).thenReturn(true);
        when(screening.screen(any())).thenReturn(screened(ScreeningKind.MODERATION_API, 0.99));

        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();
        settle();

        verify(escalator, never()).escalate(any(), any(), any());
        verify(writer).record(any(), anyInt());
    }

    @Test
    void atTheFullBudgetFindingsAreOnlyCounted() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        useShare(1.0);
        when(escalator.available()).thenReturn(true);

        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        verify(escalator, never()).escalate(any(), any(), any());
        verify(writer, never()).record(any(), anyInt());
        assertThat(pendingFlags.of(MUTE_TARGET)).isEqualTo(1);
    }

    @Test
    void episodesOfOneServerWindowGoOutInBatchesOfFive() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        when(onlinePlayers.on("lobby")).thenReturn(1_000);
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenAnswer(call -> {
            List<ReportEvidence> batch = call.getArgument(0);
            return Collections.nCopies(batch.size(), Optional.<LiveVerdict>empty());
        });

        for (int player = 1; player <= 7; player++) {
            pipeline.accept(line("p" + player, "Player" + player, "lobby", "bad", List.of("term:slurs")));
        }
        settle();

        ArgumentCaptor<List<ReportEvidence>> batches = ArgumentCaptor.captor();
        verify(escalator, times(2)).escalate(batches.capture(), any(), any());
        assertThat(batches.getAllValues()).extracting(List::size).containsExactly(5, 2);
        verify(writer, times(7)).record(any(), anyInt());
    }

    @Test
    void aBusyEscalationPoolStillRecordsTheDirectTarget() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        when(escalator.available()).thenReturn(true);
        doReturn(false).when(pool).submit(anyInt(), any());

        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        verify(escalator, never()).escalate(any(), any(), any());
        verify(writer).record(any(), anyInt());
    }

    @Test
    void aModerationApiHitOverTheTicketScoreTicketsWithoutTheLiveModel() {
        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        when(screening.screen(any())).thenReturn(screened(ScreeningKind.MODERATION_API, 0.99));

        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();
        settle();

        ArgumentCaptor<EpisodeDraft> draft = ArgumentCaptor.forClass(EpisodeDraft.class);
        verify(writer).record(draft.capture(), anyInt());
        assertThat(draft.getValue().outcomeTarget()).isEqualTo("harassment");
    }

    @Test
    void aRuleHitWithATargetTicketsWithoutTheLiveModel() {
        use(settings(LiveChatMode.OBSERVE, false, List.of()));

        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        ArgumentCaptor<EpisodeDraft> draft = ArgumentCaptor.forClass(EpisodeDraft.class);
        verify(writer).record(draft.capture(), anyInt());
        assertThat(draft.getValue().outcomeTarget()).isEqualTo(MUTE_TARGET);
        assertThat(draft.getValue().act()).isNull();
    }

    @Test
    void theLiveModelActsOnlyWhenTheAutomatedActionRulePermitsIt() {
        use(settings(LiveChatMode.ACT, true, List.of(new LiveOutcomePolicy.OutcomeRule(MUTE_TARGET, LiveOutcomeMode.ACT, 15))));
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenReturn(List.of(Optional.of(verdict(0.99, false))));

        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        ArgumentCaptor<EpisodeDraft> unquoted = ArgumentCaptor.forClass(EpisodeDraft.class);
        verify(writer).record(unquoted.capture(), anyInt());
        assertThat(unquoted.getValue().act()).isNull();

        when(escalator.escalate(any(), any(), any())).thenReturn(List.of(Optional.of(verdict(0.99, true))));
        clock.advance(Duration.ofMinutes(10));
        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        ArgumentCaptor<EpisodeDraft> quoted = ArgumentCaptor.forClass(EpisodeDraft.class);
        verify(writer, times(2)).record(quoted.capture(), anyInt());
        assertThat(quoted.getAllValues().get(1).act()).isNotNull();
    }

    @Test
    void aLowConfidenceVerdictNeverActs() {
        use(settings(LiveChatMode.ACT, true, List.of(new LiveOutcomePolicy.OutcomeRule(MUTE_TARGET, LiveOutcomeMode.ACT, 15))));
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenReturn(List.of(Optional.of(verdict(0.6, true))));

        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        ArgumentCaptor<EpisodeDraft> draft = ArgumentCaptor.forClass(EpisodeDraft.class);
        verify(writer).record(draft.capture(), anyInt());
        assertThat(draft.getValue().act()).isNull();
    }

    @Test
    void aRaidingServerEscalatesOnceAndCountsTheRest() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        when(onlinePlayers.on("lobby")).thenReturn(10);
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenReturn(List.of(Optional.empty()));

        for (int player = 1; player <= 5; player++) {
            pipeline.accept(line("p" + player, "Player" + player, "lobby", "bad", List.of("term:slurs")));
        }
        settle();
        assertThat(pendingFlags.of(MUTE_TARGET)).isZero();
        settle();

        verify(alerts).raid(eq("lobby"), anyInt());
        verify(escalator, times(1)).escalate(any(), any(), any());
        verify(writer, times(1)).record(any(), anyInt());
        assertThat(pendingFlags.of(MUTE_TARGET)).isEqualTo(4);
    }

    @Test
    void aClearedFirstRaiderHandsTheRaidToTheNextOne() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        when(onlinePlayers.on("lobby")).thenReturn(10);
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any()))
            .thenReturn(List.of(Optional.of(noViolation())))
            .thenReturn(List.of(Optional.of(verdict(0.9, true))));
        raid();

        settle();
        verify(writer, never()).record(any(), anyInt());
        settle();
        settle();

        verify(escalator, times(2)).escalate(any(), any(), any());
        verify(writer, times(1)).record(any(), anyInt());
        assertThat(pendingFlags.of(MUTE_TARGET)).isEqualTo(3);
    }

    @Test
    void aFailedFirstRaiderHandsTheRaidToTheNextOne() {
        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        when(onlinePlayers.on("lobby")).thenReturn(10);
        when(writer.record(any(), anyInt()))
            .thenThrow(new IllegalStateException("unavailable"))
            .thenReturn(new EpisodeWrite(EpisodeWrite.Result.WRITTEN, "CHAT-1", "E-1", null));
        raid();

        settle();
        settle();
        settle();

        verify(writer, times(2)).record(any(), anyInt());
        assertThat(pendingFlags.of(MUTE_TARGET)).isEqualTo(3);
    }

    @Test
    void aFindingNobodyJudgedIsTriedAgainAfterAMinute() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenReturn(List.of(Optional.empty()));
        when(screening.screen(any())).thenReturn(screened(ScreeningKind.GUARD_MODEL, 1.0));
        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();
        settle();

        clock.advance(Duration.ofSeconds(60));
        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();
        settle();

        verify(escalator, times(2)).escalate(any(), any(), any());
    }

    @Test
    void aModeLoweredWhileTheCallRunsKeepsTheEpisodeButNotTheMute() {
        use(settings(LiveChatMode.ACT, true, ACTING_RULE));
        answerAfter(() -> use(settings(LiveChatMode.OBSERVE, true, ACTING_RULE)));

        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        assertThat(recorded().act()).isNull();
    }

    @Test
    void chatModerationTurnedOffWhileTheCallRunsRecordsNothing() {
        use(settings(LiveChatMode.ACT, true, ACTING_RULE));
        answerAfter(() -> use(settings(LiveChatMode.OFF, true, ACTING_RULE)));

        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        verify(writer, never()).record(any(), anyInt());
    }

    @Test
    void rulesChangedWhileTheCallRunsKeepTheOldFingerprintAndNeverAct() {
        use(settings(LiveChatMode.ACT, true, ACTING_RULE));
        answerAfter(() -> when(calibration.fingerprint(any(), any())).thenReturn("changed"));

        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();

        EpisodeDraft draft = recorded();
        assertThat(draft.act()).isNull();
        assertThat(draft.fingerprint()).isEqualTo("fingerprint");
    }

    @Test
    void chatModerationTurnedOffWhileAnEpisodeIsQueuedMakesNoCall() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        when(escalator.available()).thenReturn(true);
        List<Runnable> queued = new ArrayList<>();
        doAnswer(call -> queued.add(call.getArgument(1))).when(pool).submit(anyInt(), any());
        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));
        settle();
        assertThat(queued).hasSize(1);

        use(settings(LiveChatMode.OFF, true, List.of()));
        queued.getFirst().run();

        verify(escalator, never()).escalate(any(), any(), any());
        verify(writer, never()).record(any(), anyInt());
    }

    @Test
    void aFindingFromBeforeChatModerationWasTurnedOffIsForgotten() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        when(escalator.available()).thenReturn(true);
        pipeline.accept(line("p1", "Alex", "lobby", "bad", List.of("term:slurs")));

        use(settings(LiveChatMode.OFF, true, List.of()));
        pipeline.tick();
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        settle();

        verify(escalator, never()).escalate(any(), any(), any());
        verify(writer, never()).record(any(), anyInt());
    }

    @Test
    void aPlayerOutsideARaidStillGetsAnEpisode() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        when(onlinePlayers.on("lobby")).thenReturn(10);
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenAnswer(call -> {
            List<ReportEvidence> batch = call.getArgument(0);
            return Collections.nCopies(batch.size(), Optional.<LiveVerdict>empty());
        });
        for (int player = 1; player <= 5; player++) {
            pipeline.accept(line("p" + player, "Player" + player, "lobby", "bad", List.of("term:slurs")));
        }
        settle();
        clearInvocations(writer);
        clock.advance(Duration.ofSeconds(LiveRaidPolicy.DEFAULTS.flaggedWindowSeconds()));

        pipeline.accept(line("bystander", "Bystander", "lobby", "bad", List.of("term:slurs")));
        settle();

        ArgumentCaptor<EpisodeDraft> draft = ArgumentCaptor.forClass(EpisodeDraft.class);
        verify(writer).record(draft.capture(), anyInt());
        assertThat(draft.getValue().playerId()).isEqualTo("bystander");
    }

    @Test
    void screeningRunsOffTheIngestThreadAndItsOutcomeLandsOnALaterTick() {
        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        when(screening.screen(any())).thenReturn(screened(ScreeningKind.MODERATION_API, 0.99));
        List<Runnable> submitted = new ArrayList<>();
        doAnswer(call -> submitted.add(call.getArgument(0))).when(screeningPool).submit(any());

        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();

        verify(screening, never()).screen(any());
        assertThat(submitted).hasSize(1);
        submitted.getFirst().run();
        pipeline.tick();
        settle();

        verify(writer).record(any(), anyInt());
    }

    @Test
    void aScreeningThatFinishesAfterChatModerationWasTurnedOffIsDropped() {
        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        when(screening.screen(any())).thenReturn(screened(ScreeningKind.MODERATION_API, 0.99));
        List<Runnable> submitted = new ArrayList<>();
        doAnswer(call -> submitted.add(call.getArgument(0))).when(screeningPool).submit(any());
        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();

        use(settings(LiveChatMode.OFF, false, List.of()));
        pipeline.tick();
        submitted.getFirst().run();
        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        pipeline.tick();
        settle();

        verify(writer, never()).record(any(), anyInt());
    }

    @Test
    void aScreeningThatFinishesAfterTheScreeningConnectionChangedIsDropped() {
        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        when(screening.screen(any())).thenReturn(screened(ScreeningKind.MODERATION_API, 0.99));
        List<Runnable> submitted = new ArrayList<>();
        doAnswer(call -> submitted.add(call.getArgument(0))).when(screeningPool).submit(any());
        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();

        pipeline.discardScreening();
        submitted.getFirst().run();
        pipeline.tick();
        settle();

        verify(writer, never()).record(any(), anyInt());
    }

    @Test
    void aBusyScreeningThreadKeepsTheBufferForTheNextTick() {
        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        when(screening.screen(any())).thenReturn(screened(ScreeningKind.MODERATION_API, 0.99));
        doReturn(false).doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return true;
        }).when(screeningPool).submit(any());

        pipeline.accept(line("p1", "Alex", "lobby", "you are awful", List.of()));
        pipeline.tick();
        verify(screening, never()).screen(any());

        pipeline.tick();
        settle();

        verify(screening, times(1)).screen(any());
        verify(writer).record(any(), anyInt());
    }

    @Test
    void raidersWhoRepeatALineAfterTheRaidStartedAreCollapsedIntoIt() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        when(onlinePlayers.on("lobby")).thenReturn(20);
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenReturn(List.of(Optional.empty()));
        for (int player = 1; player <= 5; player++) {
            pipeline.accept(line("p" + player, "Player" + player, "lobby", "bad", List.of("term:slurs")));
        }
        settle();
        clearInvocations(writer, escalator, alerts);

        for (int raider = 1; raider <= 5; raider++) {
            pipeline.accept(line("r" + raider, "Raider" + raider, "lobby", "join the bad raid server right now", List.of("term:slurs")));
        }
        settle();

        verify(alerts, never()).raid(anyString(), anyInt());
        verify(escalator, never()).escalate(any(), any(), any());
        verify(writer, never()).record(any(), anyInt());
    }

    @Test
    void leavingObserveEndsTheRaidHold() {
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        when(onlinePlayers.on("lobby")).thenReturn(20);
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenReturn(List.of(Optional.empty()));
        for (int player = 1; player <= 5; player++) {
            pipeline.accept(line("p" + player, "Player" + player, "lobby", "bad", List.of("term:slurs")));
        }
        settle();
        use(settings(LiveChatMode.MEASURE, true, List.of()));
        pipeline.tick();
        use(settings(LiveChatMode.OBSERVE, true, List.of()));
        clearInvocations(writer, escalator, alerts);

        for (int player = 6; player <= 10; player++) {
            pipeline.accept(line("p" + player, "Player" + player, "lobby", "bad", List.of("term:slurs")));
        }
        settle();

        verify(alerts).raid(eq("lobby"), anyInt());
        verify(escalator, times(1)).escalate(any(), any(), any());
        verify(writer, times(1)).record(any(), anyInt());
    }

    @Test
    void turningChatModerationOffForgetsTheChat() {
        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        pipeline.accept(line("p1", "Alex", "lobby", "hello", List.of()));
        assertThat(window.contextFor("lobby", "p1", "Alex", clock.instant(), 20, Duration.ofMinutes(2))).hasSize(1);

        use(settings(LiveChatMode.OFF, false, List.of()));
        pipeline.tick();

        assertThat(window.contextFor("lobby", "p1", "Alex", clock.instant(), 20, Duration.ofMinutes(2))).isEmpty();
    }

    @Test
    void repeatedCleanLinesNeverStartARaid() {
        use(settings(LiveChatMode.OBSERVE, false, List.of()));

        for (int player = 1; player <= 5; player++) {
            pipeline.accept(line("p" + player, "Player" + player, "lobby", "hello everyone how are you", List.of()));
        }

        verify(alerts, never()).raid(anyString(), anyInt());
    }

    @Test
    void theEleventhLineOfAWindowIsScreenedToo() {
        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        when(screening.screen(any())).thenReturn(new ScreenOutcome(ScreeningKind.MODERATION_API,
            Map.of("p1#1", ScreenScores.NONE, "p1#2", new ScreenScores(Map.of("harassment", 0.99)))));

        for (int line = 1; line <= 11; line++) {
            pipeline.accept(line("p1", "Alex", "lobby", "line " + line, List.of()));
        }
        pipeline.tick();
        settle();

        verify(screening).screen(List.of(
            new ScreenItem("p1#1", IntStream.rangeClosed(1, 10).mapToObj(line -> "line " + line).toList()),
            new ScreenItem("p1#2", List.of("line 11"))));
        assertThat(recorded().playerId()).isEqualTo("p1");
        assertThat(stats.lastHour(LiveStats.Counter.SCREENED_LINES)).isEqualTo(11);
    }

    @Test
    void linesPastTheScreeningCapAreCounted() {
        use(settings(LiveChatMode.OBSERVE, false, List.of()));
        for (int player = 0; player < ScreenBuffer.MAX_PARTS; player++) {
            pipeline.accept(line("player-" + player, "Player" + player, "lobby", "hello", List.of()));
        }
        pipeline.accept(line("player-0", "Player0", "lobby", "again", List.of()));
        assertThat(stats.lastHour(LiveStats.Counter.DROPPED_LINES)).isZero();

        pipeline.accept(line("late", "Late", "lobby", "hello", List.of()));

        assertThat(stats.lastHour(LiveStats.Counter.DROPPED_LINES)).isEqualTo(1);
    }

    private void raid() {
        for (int player = 1; player <= 5; player++) {
            pipeline.accept(line("p" + player, "Player" + player, "lobby", "bad", List.of("term:slurs")));
        }
    }

    private void answerAfter(Runnable change) {
        when(escalator.available()).thenReturn(true);
        when(escalator.escalate(any(), any(), any())).thenAnswer(call -> {
            change.run();
            return List.of(Optional.of(verdict(0.99, true)));
        });
    }

    private EpisodeDraft recorded() {
        ArgumentCaptor<EpisodeDraft> draft = ArgumentCaptor.forClass(EpisodeDraft.class);
        verify(writer).record(draft.capture(), anyInt());
        return draft.getValue();
    }

    private void settle() {
        clock.advance(Duration.ofSeconds(21));
        pipeline.tick();
    }

    private void useShare(double fraction) {
        when(usage.share(any())).thenReturn(new LiveUsage.BudgetShare(fraction, START.plus(Duration.ofDays(1))));
    }

    private void use(LiveModerationSettings settings) {
        when(store.current()).thenReturn(settings);
    }

    private static LiveModerationSettings settings(LiveChatMode mode, boolean escalation, List<LiveOutcomePolicy.OutcomeRule> rules) {
        return new LiveModerationSettings(mode, LiveVoiceMode.OFF, 1L, RULES, LiveScreenPolicy.DEFAULTS,
            new LiveEscalationPolicy(escalation, LiveUsageLimits.DEFAULTS, 20, 120),
            new LiveOutcomePolicy(rules, EnumSet.noneOf(LiveAlertKind.class), 50, 0.97, false),
            LiveRaidPolicy.DEFAULTS, LiveVoicePolicy.DEFAULTS);
    }

    private ReceivedLine line(String playerId, String username, String server, String text, List<String> hits) {
        chatLogId++;
        return new ReceivedLine(new StoredChatLine(chatLogId, playerId, "uuid-" + playerId, username, server, text, clock.instant(),
            false, hits), clock.instant());
    }

    private static ScreenOutcome screened(ScreeningKind kind, double score) {
        return new ScreenOutcome(kind, Map.of("p1#1", new ScreenScores(Map.of("harassment", score))));
    }

    private static LiveVerdict noViolation() {
        AIAnalysisResult result = AIAnalysisResult.builder().analysis("banter").createdAt(START).confidence(0.9).build();
        ReportEvidence evidence = new ReportEvidence(List.of());
        return new LiveVerdict(new ModerationVerdict(result, List.of(), evidence), evidence);
    }

    private static LiveVerdict verdict(double confidence, boolean quotesSubject) {
        AIAnalysisResult result = AIAnalysisResult.builder()
            .analysis("abusive")
            .suggestedAction(new AIAnalysisResult.SuggestedAction(4, "low"))
            .createdAt(START)
            .confidence(confidence)
            .build();
        ChatLineEvidence subjectLine = new ChatLineEvidence("L1", 0, START.toEpochMilli(), SpeakerHandles.SUBJECT, "bad");
        ReportEvidence evidence = new ReportEvidence(List.of(subjectLine));
        return new LiveVerdict(new ModerationVerdict(result, quotesSubject ? List.of(subjectLine) : List.of(), evidence), evidence);
    }
}
