package gg.modl.backend.player.sync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.notification.PlayerNotification;
import gg.modl.backend.player.notification.PlayerNotificationLinks;
import gg.modl.backend.player.notification.PlayerNotificationType;
import gg.modl.backend.player.notification.PlayerNotificationView;
import gg.modl.backend.player.notification.WaitingNotifications;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.repository.SessionReport;
import gg.modl.backend.player.service.PlayerPresence;
import gg.modl.backend.player.settings.StaffNoteSettings;
import gg.modl.backend.player.settings.StaffNoteSettingsService;
import gg.modl.backend.player.sync.MinecraftSyncService.OnlinePlayerInput;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.enforcement.PunishmentPromotion;
import gg.modl.backend.punishment.enforcement.TestMuteChannelRules;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.punishment.service.PunishmentTypesFixture;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.PendingTwoFactorDelivery;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.PanelResource;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jooq.exception.DataAccessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class MinecraftSyncServiceTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final Server server = TestServers.server("server", "admin@example.com");
    private final ImmediateUnitOfWork unitOfWork = new ImmediateUnitOfWork();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final PlayerRepository players = mock(PlayerRepository.class);
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final StaffRepository staff = mock(StaffRepository.class);
    private final PublicUrls publicUrls = mock(PublicUrls.class);
    private final RealtimeEventPublisher realtime = mock(RealtimeEventPublisher.class);
    private final PunishmentTypesFixture types = new PunishmentTypesFixture();
    private final StaffNoteSettingsService staffNoteSettings = mock(StaffNoteSettingsService.class);
    private MinecraftSyncService service;

    @BeforeEach
    void setUp() {
        service = new MinecraftSyncService(
            unitOfWork,
            clock,
            players,
            punishments,
            staff,
            new PlayerStatusCalculator(types.types(), types.thresholds(), clock),
            types.types(),
            mock(PunishmentPromotion.class),
            mock(IssuerNameResolver.class),
            mock(SyncStaffEventService.class),
            mock(SyncActiveStaffService.class),
            publicUrls,
            new WaitingNotifications(players, new PlayerNotificationLinks(publicUrls), staffNoteSettings),
            new PlayerPresence(unitOfWork, players, realtime), TestMuteChannelRules.enforcing(new PlayerStatusCalculator(types.types(), types.thresholds(), clock))
        );
    }

    @Test
    void syncReturnsTheEnvelopeWithoutAWriteWhenNothingChanges() {
        when(publicUrls.panel()).thenReturn("https://panel.example.com");

        SyncResult response = service.sync(server, "2025-01-01T00:00:00Z", List.of(), "lobby");

        assertThat(response.timestamp()).isEqualTo(NOW.minus(MinecraftSyncService.COMMIT_OVERLAP).toString());
        assertThat(response.data().pendingPunishments()).isEmpty();
        assertThat(response.data().staffNotifications()).isNotNull();
        assertThat(response.data().panelUrl()).isEqualTo("https://panel.example.com");
        assertThat(unitOfWork.writes()).isZero();
    }

    @SuppressWarnings("unchecked")
    @Test
    void syncLowercasesOnlineUuids() {
        service.sync(server, null,
            List.of(new OnlinePlayerInput("AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE", "PlayerOne", "1.2.3.4")),
            "lobby");

        ArgumentCaptor<Collection<String>> uuids = ArgumentCaptor.forClass(Collection.class);
        verify(players).findByMinecraftUuids(uuids.capture());
        assertThat(uuids.getValue()).containsExactly("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    }

    @Test
    void aSyncShowsTheNewestWaitingWarningsAndCountsTheRestUnderTheSameIdEveryTime() {
        UUID uuid = UUID.randomUUID();
        when(staffNoteSettings.get(server)).thenReturn(StaffNoteSettings.defaults());
        when(players.findByMinecraftUuids(any())).thenReturn(List.of(Player.builder().id("player-id").minecraftUuid(uuid).build()));
        when(players.findNotifications(any())).thenReturn(Map.of("player-id", IntStream.rangeClosed(1, 8)
            .mapToObj(index -> new PlayerNotification("w-" + index, PlayerNotificationType.PLAYER_WARNING.name(), "spam", Map.of(),
                NOW.plusSeconds(index))).toList()));
        List<OnlinePlayerInput> online = List.of(new OnlinePlayerInput(uuid.toString(), "Steve", null));

        List<PlayerNotificationView> shown = service.sync(server, null, online, "lobby").data().playerNotifications();
        List<PlayerNotificationView> shownAgain = service.sync(server, null, online, "lobby").data().playerNotifications();

        assertThat(shown).extracting(PlayerNotificationView::id).startsWith("w-4", "w-5", "w-6", "w-7", "w-8").hasSize(6);
        assertThat(shown).extracting(PlayerNotificationView::targetPlayerUuid).containsOnly(uuid.toString());
        assertThat(shown.getLast().data()).isEqualTo(Map.of(WaitingNotifications.COUNT, 3));
        assertThat(shownAgain).isEqualTo(shown);
        verify(players, never()).acknowledgeNotifications(any(), any());
    }

    @Test
    void syncReconcilesTheSessionsOfItsServerWithThePlayersItLists() {
        String stays = UUID.randomUUID().toString();
        SessionReport report = new SessionReport(Set.of(stays), "lobby", NOW.minus(PlayerPresence.SETTLING), NOW);
        when(players.hasSessionChanges(report)).thenReturn(true);

        service.sync(server, null, List.of(new OnlinePlayerInput(stays, "Stays", null)), "lobby");

        verify(players).reconcileSessions(report);
        assertThat(unitOfWork.writes()).isEqualTo(1);
    }

    @Test
    void aPlayerWhoseSessionTheSyncChangedHasTheirPlayerWindowRefreshed() {
        String stays = UUID.randomUUID().toString();
        String left = UUID.randomUUID().toString();
        SessionReport report = new SessionReport(Set.of(stays), "lobby", NOW.minus(PlayerPresence.SETTLING), NOW);
        when(players.hasSessionChanges(report)).thenReturn(true);
        when(players.reconcileSessions(report)).thenReturn(Set.of(left));

        service.sync(server, null, List.of(new OnlinePlayerInput(stays, "Stays", null)), "lobby");

        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, left);
        verify(realtime, never()).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, stays);
    }

    @Test
    void syncThatChangesNoSessionTakesNoWriter() {
        String stays = UUID.randomUUID().toString();

        service.sync(server, null, List.of(new OnlinePlayerInput(stays, "Stays", null)), " ");

        verify(players).hasSessionChanges(new SessionReport(Set.of(stays), null, NOW.minus(PlayerPresence.SETTLING), NOW));
        verify(players, never()).reconcileSessions(any());
        assertThat(unitOfWork.writes()).isZero();
    }

    @Test
    void aSyncListingTheMostOnlinePlayersAWireRequestMayCarryIsAccepted() {
        List<OnlinePlayerInput> listed = IntStream.range(0, RequestValidationLimits.SYNC_ONLINE_PLAYERS_MAX)
            .mapToObj(index -> new OnlinePlayerInput(new UUID(0, index).toString(), "Steve", null)).toList();

        assertThat(service.sync(server, null, listed, "lobby")).isNotNull();
        assertThatThrownBy(() -> service.sync(server, null, Stream.concat(listed.stream(),
            Stream.of(new OnlinePlayerInput(new UUID(1, 0).toString(), "Alex", null))).toList(), "lobby"))
            .isInstanceOf(ValidationException.class);
    }

    @Test
    void aTwoFactorDeliveryIsClearedForTheSessionThatWasRead() {
        Staff pending = Staff.builder().id("staff-1").assignedMinecraftUuid("staff-uuid")
            .twoFactorSessionIp("203.0.113.7").twoFactorSessionExpiresAt(NOW.toEpochMilli()).build();
        when(staff.findWithPendingTwoFactorDelivery()).thenReturn(List.of(pending));

        SyncResult response = service.sync(server, null, List.of(), "lobby");

        assertThat(response.data().staff2faVerifications())
            .containsExactly(new Staff2faVerificationView("staff-uuid", "203.0.113.7"));
        verify(staff).clearPendingTwoFactorDelivery(List.of(new PendingTwoFactorDelivery("staff-1", NOW)));
    }

    @Test
    void aFailedTwoFactorClearFailsTheSyncSoThePluginRetries() {
        Staff pending = Staff.builder().id("staff-1").assignedMinecraftUuid("staff-uuid")
            .twoFactorSessionIp("203.0.113.7").twoFactorSessionExpiresAt(NOW.toEpochMilli()).build();
        when(staff.findWithPendingTwoFactorDelivery()).thenReturn(List.of(pending));
        DataAccessException failure = new DataAccessException("database unavailable");
        when(staff.clearPendingTwoFactorDelivery(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.sync(server, null, List.of(), "lobby"))
            .isSameAs(failure);
    }

    @Test
    void aKickIsDeliveredOnlyInTheSessionItWasIssuedIn() {
        Punishment kick = PunishmentStore.draft("KICKKKKK", PunishmentStore.KICK, null, null, null);

        assertThat(syncOfPlayerOnlineSince(kick.getIssued().minusSeconds(60), kick).data().pendingPunishments())
            .extracting(entry -> entry.punishment().id()).containsExactly("KICKKKKK");
        assertThat(syncOfPlayerOnlineSince(kick.getIssued().plusSeconds(20), kick).data().pendingPunishments()).isEmpty();
    }

    @Test
    void aRolledBackKickIsNotDeliveredWhileAnUndeliveredOneStillIs() {
        Punishment waiting = PunishmentStore.draft("KICKKKKK", PunishmentStore.KICK, null, null, null);
        Punishment rolledBack = PunishmentStore.draft("KICKROLL", PunishmentStore.KICK, null, null, null);
        rolledBack.getModifications().add(PunishmentStore.change("M1", "ROLLBACK", NOW.minusSeconds(1), null));

        SyncResult response = syncOfPlayerOnlineSince(waiting.getIssued().minusSeconds(60), waiting, rolledBack);

        assertThat(response.data().pendingPunishments()).extracting(entry -> entry.punishment().id()).containsExactly("KICKKKKK");
        assertThat(response.data().recentlyModifiedPunishments()).extracting(entry -> entry.punishment().id())
            .containsExactly("KICKROLL");
    }

    @Test
    void anOutOfRangeLastSyncIsClamped() {
        when(players.findByMinecraftUuids(any())).thenReturn(
            List.of(Player.builder().id("player0000000001").minecraftUuid(UUID.randomUUID()).build()));

        service.sync(server, "-100000-01-01T00:00:00Z",
            List.of(new OnlinePlayerInput(UUID.randomUUID().toString(), "Steve", null)), null);

        verify(punishments).findSyncRelevant(List.of("player0000000001"), Instant.EPOCH, NOW);
    }

    @Test
    void aFutureLastSyncIsClampedToNow() {
        when(players.findByMinecraftUuids(any())).thenReturn(
            List.of(Player.builder().id("player0000000001").minecraftUuid(UUID.randomUUID()).build()));

        SyncResult response = service.sync(server, NOW.plusSeconds(3600).toString(),
            List.of(new OnlinePlayerInput(UUID.randomUUID().toString(), "Steve", null)), null);

        Instant clamped = NOW.minus(MinecraftSyncService.COMMIT_OVERLAP);
        verify(punishments).findSyncRelevant(List.of("player0000000001"), clamped, NOW);
        assertThat(response.timestamp()).isEqualTo(clamped.toString());
    }

    private SyncResult syncOfPlayerOnlineSince(Instant login, Punishment... stored) {
        UUID uuid = UUID.randomUUID();
        Player player = Player.builder().id("player0000000001").minecraftUuid(uuid).build();
        player.data().setLastLogin(login);
        when(players.findByMinecraftUuids(any())).thenReturn(List.of(player));
        when(punishments.findSyncRelevant(any(), any(), any())).thenReturn(Map.of(player.getId(), List.of(stored)));
        return service.sync(server, null, List.of(new OnlinePlayerInput(uuid.toString(), "Steve", null)), null);
    }
}
