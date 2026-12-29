package gg.modl.backend.livemoderation.episode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.decision.AiDecision;
import gg.modl.backend.ai.decision.AiDecisions;
import gg.modl.backend.ai.settings.AIModerationSettingsService;
import gg.modl.backend.ai.settings.AiPunishmentEligibility;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.livemoderation.outcome.AgreementRecorder;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRepository;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRow;
import gg.modl.backend.livemoderation.repository.EpisodeDecision;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentOperationResult;
import gg.modl.backend.punishment.data.PunishmentOperationStatus;
import gg.modl.backend.punishment.repository.PlayerPunishmentLock;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.PunishmentLifecycleService;
import gg.modl.backend.punishment.service.PunishmentModificationAuthorizer;
import gg.modl.backend.punishment.service.PunishmentMutationService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.service.ReportCloser;
import gg.modl.backend.ticket.service.TicketChangeAuthorizer;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class AutomodEpisodeServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String EMAIL = "alice@example.com";
    private static final PunishmentIssuer ALICE = PunishmentIssuer.staff("Alice", "staff-alice");
    private static final UUID PLAYER_UUID = UUID.randomUUID();

    private final Server server = TestServers.server("server", "owner@example.com");
    private final AutomodEpisodeRepository episodes = mock(AutomodEpisodeRepository.class);
    private final AgreementRecorder agreements = mock(AgreementRecorder.class);
    private final PlayerRepository players = mock(PlayerRepository.class);
    private final PunishmentLifecycleService punishments = mock(PunishmentLifecycleService.class);
    private final PunishmentMutationService mutations = mock(PunishmentMutationService.class);
    private final PunishmentRepository punishmentRecords = mock(PunishmentRepository.class);
    private final PunishmentModificationAuthorizer modificationAuthorizer = mock(PunishmentModificationAuthorizer.class);
    private final IssuerNameResolver issuerNames = mock(IssuerNameResolver.class);
    private final PlayerPunishmentLock playerLock = mock(PlayerPunishmentLock.class);
    private final ReportCloser reportCloser = mock(ReportCloser.class);
    private final AiDecisions decisions = mock(AiDecisions.class);
    private final AutomodEpisodeService service = new AutomodEpisodeService(episodes, agreements, players,
        playerLock, punishments, mutations, punishmentRecords, modificationAuthorizer,
        mock(AIModerationSettingsService.class), mock(AiPunishmentEligibility.class), issuerNames, mock(TicketChangeAuthorizer.class),
        reportCloser, mock(TicketPanelInvalidation.class), decisions, new ImmediateUnitOfWork(), new MutableClock(NOW));

    @BeforeEach
    void setUp() {
        Player player = mock(Player.class);
        when(player.getId()).thenReturn("p1");
        when(player.getMinecraftUuid()).thenReturn(PLAYER_UUID);
        when(players.findByIds(anyList())).thenReturn(List.of(player));
        when(issuerNames.panelIssuer(server, EMAIL)).thenReturn(ALICE);
        when(agreements.decideInUnit(any(), anyBoolean(), any(), any(), any())).thenReturn(true);
    }

    @Test
    void applyingAnEpisodeWithAnAutomatedMuteConfirmsItInsteadOfPunishingAgain() {
        pending(episode("P-1"));

        service.apply(server, "CHAT-1", "E-1", EMAIL);

        verify(modificationAuthorizer).requireMayConfirm(server, EMAIL);
        verify(mutations).confirmAutomated(server, PLAYER_UUID, "P-1", ALICE, null);
        verify(agreements).decideInUnit(any(), eq(true), eq("Alice"), eq(NOW), isNull());
        verify(punishments, never()).createSuggestedPunishment(any(), any(), any(), any());
    }

    @Test
    void dismissingAnUnconfirmedAutomatedMutePardonsItAndLetsThePardonReportTheDecision() {
        pending(episode("P-1"));
        awaiting("P-1", true);
        when(punishments.pardonPunishment(eq(server), eq("P-1"), eq("Alice"), eq("staff-alice"), any(), isNull()))
            .thenReturn(new PunishmentOperationResult(PunishmentOperationStatus.SUCCESS, "ok", true, 1));

        service.dismiss(server, "CHAT-1", "E-1", EMAIL);

        verify(modificationAuthorizer).requireMayPardon(server, EMAIL);
        verify(punishments).pardonPunishment(eq(server), eq("P-1"), eq("Alice"), eq("staff-alice"),
            eq(AutomodEpisodeService.DISMISSED_REASON), isNull());
        verify(agreements).decideInUnit(any(), eq(false), eq("Alice"), eq(NOW), isNull());
        verify(decisions, never()).suggestionDecided(any(), any(), any(), any());
    }

    @Test
    void dismissingAFlaggedEpisodeReportsTheDecisionOnce() {
        pending(episode(null));

        service.dismiss(server, "CHAT-1", "E-1", EMAIL);

        verify(punishments, never()).pardonPunishment(any(), any(), any(), any(), any(), any());
        verify(decisions, times(1)).suggestionDecided("CHAT-1", null, AiDecision.DISMISSED, ALICE);
    }

    @Test
    void thePlayerIsLockedBeforeTheEpisodeIsCheckedAgain() {
        pending(episode("P-1"));

        service.apply(server, "CHAT-1", "E-1", EMAIL);

        InOrder order = inOrder(episodes, playerLock, mutations);
        order.verify(episodes).findEpisode("E-1");
        order.verify(playerLock).lock("p1");
        order.verify(episodes).findEpisode("E-1");
        order.verify(mutations).confirmAutomated(any(), any(), any(), any(), any());
    }

    @Test
    void aDecisionAnotherStaffMemberTookFirstRefusesTheWholeUnit() {
        pending(episode("P-1"));
        when(agreements.decideInUnit(any(), anyBoolean(), any(), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.apply(server, "CHAT-1", "E-1", EMAIL))
            .isInstanceOfSatisfying(ConflictException.class, refused ->
                assertThat(refused.getMachineCode()).isEqualTo(AutomodEpisodeService.EPISODE_DECIDED));
        verifyNoInteractions(reportCloser);
    }

    @Test
    void aTicketWithAnotherPendingFindingStaysOpen() {
        pending(episode("P-1"));
        when(episodes.hasPending("CHAT-1")).thenReturn(true);

        service.apply(server, "CHAT-1", "E-1", EMAIL);

        verifyNoInteractions(reportCloser);
    }

    private void pending(AutomodEpisodeRow episode) {
        when(episodes.findEpisode("E-1")).thenReturn(Optional.of(episode));
    }

    private void awaiting(String punishmentId, boolean awaitsConfirmation) {
        Punishment punishment = mock(Punishment.class);
        when(punishment.awaitsConfirmation()).thenReturn(awaitsConfirmation);
        when(punishmentRecords.lockById(punishmentId)).thenReturn(Optional.of(new PunishmentRecord("p1", PLAYER_UUID.toString(), "Alex",
            punishment, 1)));
    }

    private static AutomodEpisodeRow episode(@Nullable String punishmentId) {
        return new AutomodEpisodeRow("E-1", "CHAT-1", "p1", "4", EpisodeSource.CHAT, NOW, List.of(), null, EpisodeDecision.PENDING,
            null, null, punishmentId, "fingerprint");
    }
}
