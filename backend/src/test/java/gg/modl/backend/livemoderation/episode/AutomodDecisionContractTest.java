package gg.modl.backend.livemoderation.episode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.decision.AiDecisions;
import gg.modl.backend.ai.decision.PunishedOffences;
import gg.modl.backend.ai.settings.AIModerationSettings;
import gg.modl.backend.ai.settings.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.ai.settings.AIModerationSettingsService;
import gg.modl.backend.ai.settings.AiPunishmentEligibility;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.outcome.AgreementRecorder;
import gg.modl.backend.livemoderation.outcome.AutomodDigest;
import gg.modl.backend.livemoderation.outcome.DemotionWatcher;
import gg.modl.backend.livemoderation.outcome.EpisodeDraft;
import gg.modl.backend.livemoderation.outcome.EpisodeWrite;
import gg.modl.backend.livemoderation.outcome.LiveOutcomeWriter;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRow;
import gg.modl.backend.livemoderation.repository.EpisodeDecision;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.livemoderation.repository.JooqAutomodEpisodeRepository;
import gg.modl.backend.livemoderation.repository.JooqLiveOutcomeRepository;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveChatMode;
import gg.modl.backend.livemoderation.settings.LiveEscalationPolicy;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveOutcomeMode;
import gg.modl.backend.livemoderation.settings.LiveOutcomePolicy;
import gg.modl.backend.livemoderation.settings.LiveRaidPolicy;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument;
import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.livemoderation.settings.LiveVoicePolicy;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettings;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettingsService;
import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.punishment.service.PunishmentModificationAuthorizer;
import gg.modl.backend.punishment.service.PunishmentServices;
import gg.modl.backend.punishment.type.DurationDetail;
import gg.modl.backend.punishment.type.OffenseLevelDurations;
import gg.modl.backend.punishment.type.PunishmentDurations;
import gg.modl.backend.punishment.type.PunishmentPoints;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.ExternalDialectTest;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.media.TicketEvidenceService;
import gg.modl.backend.ticket.service.TicketChangeAuthorizer;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class AutomodDecisionContractTest {
    private static final Server SERVER = TestServers.server("server", "owner@example.com");
    private static final String EMAIL = PunishmentServices.ACTING_EMAIL;
    private static final PunishmentIssuer ALICE = PunishmentIssuer.staff("Alice", "staff-alice");
    private static final int CHAT_ABUSE = 30;
    private static final int UNCONFIGURED = 31;
    private static final String TARGET = Integer.toString(CHAT_ABUSE);
    private static final long WAIT_SECONDS = 60;

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void anAutomatedMuteLeavesTheTicketOpenAndTheNextFindingJoinsIt(DialectTarget target) {
        try (Desk desk = Desk.open(target, dataDirectory)) {
            EpisodeWrite muted = desk.record(CHAT_ABUSE, true);
            EpisodeWrite next = desk.record(CHAT_ABUSE, true);

            assertThat(muted.punishmentId()).isNotNull();
            assertThat(next.punishmentId()).isNull();
            assertThat(next.ticketId()).isEqualTo(muted.ticketId());
            assertThat(desk.status(muted)).isEqualTo(TicketStatus.OPEN);
            assertThat(desk.punishments()).singleElement()
                .satisfies(punishment -> assertThat(punishment.awaitsConfirmation()).isTrue());
        }
    }

    @SqlContractTest
    void applyingTheLastPendingFindingClosesTheTicket(DialectTarget target) {
        try (Desk desk = Desk.open(target, dataDirectory)) {
            EpisodeWrite first = desk.record(CHAT_ABUSE, false);
            EpisodeWrite second = desk.record(CHAT_ABUSE, false);

            desk.service().apply(SERVER, first.ticketId(), first.episodeId(), EMAIL);
            assertThat(desk.status(first)).isEqualTo(TicketStatus.OPEN);
            desk.service().apply(SERVER, second.ticketId(), second.episodeId(), EMAIL);

            assertThat(desk.status(first)).isEqualTo(TicketStatus.CLOSED);
            assertThat(desk.punishments()).hasSize(2);
            assertThat(desk.decisions(first)).containsOnly(EpisodeDecision.AGREED);
        }
    }

    @SqlContractTest
    void confirmingTheLastAutomatedMuteClosesTheTicket(DialectTarget target) {
        try (Desk desk = Desk.open(target, dataDirectory)) {
            EpisodeWrite muted = desk.record(CHAT_ABUSE, true);

            desk.service().apply(SERVER, muted.ticketId(), muted.episodeId(), EMAIL);

            assertThat(desk.status(muted)).isEqualTo(TicketStatus.CLOSED);
            assertThat(desk.punishments()).singleElement()
                .satisfies(punishment -> assertThat(punishment.awaitsConfirmation()).isFalse());
        }
    }

    @SqlContractTest
    void dismissingAnAutomatedMutePardonsItAndLeavesTheTicketOpen(DialectTarget target) {
        try (Desk desk = Desk.open(target, dataDirectory)) {
            EpisodeWrite muted = desk.record(CHAT_ABUSE, true);

            desk.service().dismiss(SERVER, muted.ticketId(), muted.episodeId(), EMAIL);

            assertThat(desk.status(muted)).isEqualTo(TicketStatus.OPEN);
            assertThat(desk.punishments()).singleElement().satisfies(punishment -> assertThat(punishment.isPardoned()).isTrue());
            assertThat(desk.decisions(muted)).containsExactly(EpisodeDecision.DISAGREED);
        }
    }

    @SqlContractTest
    void aFindingThatCannotBeAppliedIsRefusedWithoutAPunishment(DialectTarget target) {
        try (Desk desk = Desk.open(target, dataDirectory)) {
            EpisodeWrite unsuggested = desk.record(null, false);
            EpisodeWrite ineligible = desk.record(UNCONFIGURED, false);
            EpisodeWrite dismissed = desk.record(CHAT_ABUSE, false);
            desk.service().dismiss(SERVER, dismissed.ticketId(), dismissed.episodeId(), EMAIL);

            refuses(desk, unsuggested.ticketId(), unsuggested.episodeId(), AutomodEpisodeService.EPISODE_NO_SUGGESTION);
            refuses(desk, ineligible.ticketId(), ineligible.episodeId(), AutomodEpisodeService.EPISODE_TYPE_INELIGIBLE);
            refuses(desk, dismissed.ticketId(), dismissed.episodeId(), AutomodEpisodeService.EPISODE_DECIDED);
            refuses(desk, dismissed.ticketId(), "unknown", AutomodEpisodeService.EPISODE_NOT_FOUND);
            refuses(desk, "CHAT-000000", dismissed.episodeId(), AutomodEpisodeService.EPISODE_NOT_FOUND);

            assertThat(desk.punishments()).isEmpty();
            assertThat(desk.status(dismissed)).isEqualTo(TicketStatus.OPEN);
        }
    }

    @ExternalDialectTest
    void twoAppliesAtOnceGiveOnePunishment(DialectTarget target) throws Exception {
        try (Desk desk = Desk.open(target, dataDirectory)) {
            EpisodeWrite finding = desk.record(CHAT_ABUSE, false);
            Runnable apply = () -> desk.service().apply(SERVER, finding.ticketId(), finding.episodeId(), EMAIL);

            assertThat(refusalsOf(apply, apply)).containsExactly(AutomodEpisodeService.EPISODE_DECIDED);

            assertThat(desk.punishments()).hasSize(1);
            assertThat(desk.decisions(finding)).containsExactly(EpisodeDecision.AGREED);
        }
    }

    @ExternalDialectTest
    void anApplyAgainstADismissLeavesOneDecision(DialectTarget target) throws Exception {
        try (Desk desk = Desk.open(target, dataDirectory)) {
            EpisodeWrite finding = desk.record(CHAT_ABUSE, false);

            assertThat(refusalsOf(() -> desk.service().apply(SERVER, finding.ticketId(), finding.episodeId(), EMAIL),
                () -> desk.service().dismiss(SERVER, finding.ticketId(), finding.episodeId(), EMAIL)))
                .containsExactly(AutomodEpisodeService.EPISODE_DECIDED);

            boolean agreed = desk.decisions(finding).equals(List.of(EpisodeDecision.AGREED));
            assertThat(desk.punishments()).hasSize(agreed ? 1 : 0);
        }
    }

    private static void refuses(Desk desk, String ticketId, String episodeId, String code) {
        assertThatThrownBy(() -> desk.service().apply(SERVER, ticketId, episodeId, EMAIL))
            .isInstanceOfSatisfying(BaseApplicationException.class, refused -> assertThat(refused.getMachineCode()).isEqualTo(code));
    }

    private static List<String> refusalsOf(Runnable first, Runnable second) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> running = new ArrayList<>();
            for (Runnable decision : List.of(first, second)) {
                running.add(threads.submit(() -> {
                    start.await(WAIT_SECONDS, TimeUnit.SECONDS);
                    decision.run();
                    return null;
                }));
            }
            List<String> refusals = new ArrayList<>();
            for (Future<?> decision : running) {
                try {
                    decision.get(WAIT_SECONDS, TimeUnit.SECONDS);
                } catch (ExecutionException refused) {
                    assertThat(refused.getCause()).isInstanceOf(BaseApplicationException.class);
                    refusals.add(((BaseApplicationException) refused.getCause()).getMachineCode());
                }
            }
            return refusals;
        } finally {
            threads.shutdownNow();
        }
    }

    private record Desk(TicketHarness harness, PunishmentStore store, String playerId, LiveOutcomeWriter writer,
                        JooqAutomodEpisodeRepository episodes, AutomodEpisodeService service) implements AutoCloseable {
        static Desk open(DialectTarget target, Path dataDirectory) {
            TicketHarness harness = TicketHarness.start(target, dataDirectory);
            PunishmentStore store = PunishmentStore.on(harness.database());
            PunishmentTypeService types = types();
            PunishmentServices punishments = PunishmentServices.on(harness.database(), store, types, thresholds(), harness.ticketService());
            InstanceContext instance = mock(InstanceContext.class);
            when(instance.instance()).thenReturn(SERVER);
            IssuerNameResolver issuers = mock(IssuerNameResolver.class);
            when(issuers.panelIssuer(SERVER, EMAIL)).thenReturn(ALICE);
            AIModerationSettingsService aiSettings = mock(AIModerationSettingsService.class);
            when(aiSettings.getAIModerationSettings(SERVER)).thenReturn(AIModerationSettings.builder()
                .aiPunishmentConfigs(Map.of(TARGET, new AIPunishmentConfig(TARGET, "Chat Abuse", "Abusive chat", true)))
                .build());
            LiveModerationSettingsStore settings = mock(LiveModerationSettingsStore.class);
            when(settings.current()).thenReturn(acting());

            JooqAutomodEpisodeRepository episodes = new JooqAutomodEpisodeRepository(harness.database().dsl());
            AgreementRecorder agreements = new AgreementRecorder(episodes,
                new JooqLiveOutcomeRepository(harness.database().dsl(), harness.database().unitOfWork()), mock(DemotionWatcher.class),
                issuers, instance, harness.database().unitOfWork(), harness.database().sequencer());
            LiveOutcomeWriter writer = new LiveOutcomeWriter(episodes, harness.inserter(), mock(TicketEvidenceService.class),
                punishments.lifecycle(), store.lock(), new PunishedOffences(store.punishments()), settings, harness.panelInvalidation(),
                instance, mock(AutomodDigest.class), mock(LiveModerationNotices.class), harness.database().unitOfWork(),
                harness.database().clock());
            AutomodEpisodeService service = new AutomodEpisodeService(episodes, agreements, store.players(), store.lock(),
                punishments.lifecycle(), punishments.mutations(), store.punishments(), mock(PunishmentModificationAuthorizer.class),
                aiSettings, new AiPunishmentEligibility(types), issuers, mock(TicketChangeAuthorizer.class), harness.reportCloser(),
                harness.panelInvalidation(), mock(AiDecisions.class), harness.database().unitOfWork(), harness.database().clock());
            return new Desk(harness, store, store.addPlayer("p1"), writer, episodes, service);
        }

        EpisodeWrite record(@Nullable Integer suggestedType, boolean acts) {
            Instant now = harness.database().clock().instant();
            AIAnalysisResult verdict = AIAnalysisResult.builder()
                .analysis("abusive chat")
                .suggestedAction(suggestedType == null ? null : new AIAnalysisResult.SuggestedAction(suggestedType, "low"))
                .createdAt(now)
                .confidence(0.95)
                .build();
            EpisodeDraft.AutomatedMute act = acts ? new EpisodeDraft.AutomatedMute(CHAT_ABUSE, "low", 15, "abusive chat", now) : null;
            return writer.record(new EpisodeDraft(playerId, PunishmentStore.uuidOf(playerId).toString(), "Player_p1", TARGET,
                EpisodeSource.CHAT, List.of(), verdict, "fingerprint", act), 50);
        }

        TicketStatus status(EpisodeWrite written) {
            return harness.stored(written.ticketId()).getStatus();
        }

        List<EpisodeDecision> decisions(EpisodeWrite written) {
            return episodes.findByTicket(written.ticketId()).stream().map(AutomodEpisodeRow::decision).toList();
        }

        List<Punishment> punishments() {
            return store.punishments().findByPlayer(playerId);
        }

        @Override
        public void close() {
            harness.close();
        }

        private static LiveModerationSettings acting() {
            LiveOutcomePolicy outcomes = new LiveOutcomePolicy(
                List.of(new LiveOutcomePolicy.OutcomeRule(TARGET, LiveOutcomeMode.ACT, 15)), EnumSet.noneOf(LiveAlertKind.class), 50, null, false);
            return new LiveModerationSettings(LiveChatMode.ACT, LiveVoiceMode.OFF, 1L, LiveRuleDocument.DEFAULTS, LiveScreenPolicy.DEFAULTS,
                LiveEscalationPolicy.DEFAULTS, outcomes, LiveRaidPolicy.DEFAULTS, LiveVoicePolicy.DEFAULTS);
        }

        private static PunishmentTypeService types() {
            OffenseLevelDurations mutes = new OffenseLevelDurations(new DurationDetail(1, "days", "mute"),
                new DurationDetail(2, "days", "mute"), new DurationDetail(4, "days", "mute"));
            PunishmentTypeService types = mock(PunishmentTypeService.class);
            List<PunishmentType> live = List.of(muting(CHAT_ABUSE, "Chat Abuse", mutes), muting(UNCONFIGURED, "Spam", mutes));
            when(types.getPunishmentTypes(any())).thenReturn(live);
            when(types.getPunishmentTypeByOrdinal(any(), anyInt())).thenReturn(Optional.empty());
            for (PunishmentType type : live) {
                when(types.getPunishmentTypeByOrdinal(any(), eq(type.getOrdinal()))).thenReturn(Optional.of(type));
                when(types.getPunishmentTypeName(any(), eq(type.getOrdinal()))).thenReturn(type.getName());
            }
            return types;
        }

        private static PunishmentType muting(int ordinal, String name, OffenseLevelDurations mutes) {
            return PunishmentType.builder()
                .ordinal(ordinal)
                .name(name)
                .category("Social")
                .points(new PunishmentPoints(1, 2, 3))
                .durations(new PunishmentDurations(mutes, mutes, mutes))
                .build();
        }

        private static OffenderThresholdSettingsService thresholds() {
            OffenderThresholdSettingsService thresholds = mock(OffenderThresholdSettingsService.class);
            when(thresholds.getThresholdSettings(any())).thenReturn(OffenderThresholdSettings.builder()
                .gameplay(new OffenderThresholdSettings.CategoryThresholds(4, 12, 6))
                .social(new OffenderThresholdSettings.CategoryThresholds(4, 8, 6))
                .build());
            return thresholds;
        }
    }
}
