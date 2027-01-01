package gg.modl.backend.player.service;

import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.player.settings.StaffNoteSettings;
import gg.modl.backend.punishment.data.MuteStanding;
import gg.modl.backend.support.TestServers;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import gg.modl.backend.player.notification.PlayerNotificationLinks;
import gg.modl.backend.player.sync.SyncProtoFactory;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.enforcement.TestMuteChannelRules;
import gg.modl.backend.punishment.service.PunishmentLifecycleService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.MinecraftEvidenceLinks;
import gg.modl.backend.punishment.view.MinecraftPunishmentViews;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentStatus;
import gg.modl.backend.player.dto.request.AcknowledgeNotificationsRequest;
import gg.modl.backend.player.dto.response.AcknowledgeResult;
import gg.modl.backend.player.dto.response.CreateNoteResult;
import gg.modl.backend.player.dto.response.PaginatedNotesResult;
import gg.modl.backend.punishment.dto.response.PaginatedPunishmentsResult;
import gg.modl.backend.punishment.dto.response.PardonResult;
import gg.modl.backend.player.dto.response.PlayerNoteView;
import gg.modl.backend.punishment.dto.response.PunishmentStanding;
import gg.modl.backend.punishment.dto.response.PunishmentView;
import gg.modl.backend.player.notification.PlayerNotification;
import gg.modl.backend.player.notification.WaitingNotifications;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.ticket.service.MinecraftTicketService;
import gg.modl.proto.fixtures.NoticeFields;
import gg.modl.proto.modl.v1.PanelResource;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MinecraftPlayerServiceTest {
    private static final Server SERVER = TestServers.server("server", "admin@example.com");
    private static final UUID PLAYER = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final MinecraftIssuer CONSOLE = MinecraftIssuer.of(null, true);
    private static final String NORMALISED = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

    @Mock
    private PlayerService playerService;

    @Mock
    private PlayerRepository playerRepository;

    @Mock
    private MinecraftTicketService minecraftTicketService;

    @Mock
    private PlayerStatusCalculator statusCalculator;

    @Mock
    private PunishmentTypeService punishmentTypeService;

    @Mock
    private PunishmentLifecycleService punishmentLifecycleService;

    @Mock
    private IssuerNameResolver issuerNameResolver;

    @Mock
    private MinecraftIssuerAuthorizer issuerAuthorizer;

    @Mock
    private PublicUrls publicUrls;

    @Mock
    private RealtimeEventPublisher realtimeEventPublisher;

    private final ImmediateUnitOfWork unitOfWork = new ImmediateUnitOfWork();

    private MinecraftPlayerService minecraftPlayerService;

    @BeforeEach
    void setUp() {
        PlayerNotes playerNotes = new PlayerNotes(playerRepository, unitOfWork, realtimeEventPublisher);
        minecraftPlayerService = new MinecraftPlayerService(
            playerService,
            playerRepository,
            minecraftTicketService,
            statusCalculator,
            punishmentTypeService,
            punishmentLifecycleService,
            issuerNameResolver,
            issuerAuthorizer,
            new MutableClock(NOW),
            new MinecraftPunishmentViews(statusCalculator,
                new MinecraftEvidenceLinks(new StoredMediaLinks(mock(ObjectStorage.class)), publicUrls), TestMuteChannelRules.enforcing(statusCalculator)),
            playerNotes,
            StaffNotes.rules(new MutableClock(NOW)),
            new PlayerWarnings(playerRepository, playerNotes, unitOfWork, issuerNameResolver, realtimeEventPublisher, new SyncProtoFactory(),
                new PlayerNotificationLinks(publicUrls), new MutableClock(NOW)),
            new PlayerPresence(unitOfWork, playerRepository, realtimeEventPublisher),
            new WaitingNotifications(playerRepository, new PlayerNotificationLinks(publicUrls),
                StaffNotes.settings(StaffNoteSettings.defaults()))
        );
    }

    @Test
    void notesAndWarningsShareOneLimitThatTheConsoleDoesNotHave() {
        when(playerRepository.findByMinecraftUuid(PLAYER.toString()))
            .thenReturn(Optional.of(Player.builder().id("player-id").minecraftUuid(PLAYER).build()));
        int perMinute = StaffNoteSettings.defaults().getNotesPerMinute();
        for (int index = 0; index < perMinute; index++) {
            note(index % 2 == 0 ? PlayerNoteKind.NOTE : PlayerNoteKind.WARNING, "text", MinecraftIssuer.of("staff-1", false));
        }

        assertThatThrownBy(() -> note(PlayerNoteKind.NOTE, "text", MinecraftIssuer.of("staff-1", false)))
            .isInstanceOf(TooManyRequestsException.class);
        for (int index = 0; index <= perMinute; index++) {
            note(PlayerNoteKind.WARNING, "text", MinecraftIssuer.of(null, true));
        }
        verify(playerRepository, times(2 * perMinute + 1)).addNote(eq("player-id"), any());
    }

    @ParameterizedTest
    @EnumSource(PlayerNoteKind.class)
    void aNoteOfOnlySpacesIsRefused(PlayerNoteKind kind) {
        assertThatThrownBy(() -> note(kind, " \u00A0 ", MinecraftIssuer.of(null, true))).isInstanceOf(ValidationException.class);

        verify(playerRepository, never()).addNote(any(), any());
    }

    private void note(PlayerNoteKind kind, String text, MinecraftIssuer issuer) {
        minecraftPlayerService.createNote(SERVER, PLAYER.toString(), kind, text, "Mod", issuer);
    }

    @Test
    void aWarningIsKeptForThePlayerInTheSameWriteAndPushedOnlyAfterItCommits() {
        Server server = TestServers.server("server", "admin@example.com");
        Player player = Player.builder().id("player-id").minecraftUuid(UUID.randomUUID()).build();
        when(playerRepository.findByMinecraftUuid(player.getMinecraftUuid().toString())).thenReturn(Optional.of(player));
        when(issuerNameResolver.resolve(null, "Console", server)).thenReturn("Console");
        doAnswer(invocation -> {
            assertTrue(unitOfWork.insideWrite());
            assertTrue(mockingDetails(realtimeEventPublisher).getInvocations().isEmpty());
            return null;
        }).when(playerRepository).addNotification(eq("player-id"), any());

        minecraftPlayerService.createNote(
            server, player.getMinecraftUuid().toString(), PlayerNoteKind.WARNING, "spam", "Console", CONSOLE);

        ArgumentCaptor<PlayerNotification> stored = ArgumentCaptor.forClass(PlayerNotification.class);
        verify(playerRepository).addNotification(eq("player-id"), stored.capture());
        PlayerNotification notice = stored.getValue();
        assertEquals(PlayerWarnings.NOTIFICATION_TYPE, notice.type());
        assertEquals(Map.of(PlayerWarnings.ISSUER, "Console", PlayerWarnings.REASON, "spam"), notice.data());
        assertEquals(Set.copyOf(NoticeFields.playerNotification(PlayerWarnings.NOTIFICATION_TYPE)), notice.data().keySet());
        assertEquals(NOW, notice.createdAt());
        assertEquals(1, unitOfWork.writes());
        verify(realtimeEventPublisher).invalidatePanel(
            server, PanelResource.PANEL_RESOURCE_PLAYERS, player.getMinecraftUuid().toString());
        verify(realtimeEventPublisher).pushPlayerNotifications(eq(server), argThat(pushed -> pushed.size() == 1
            && pushed.getFirst().getId().equals(notice.id())
            && pushed.getFirst().getType().equals(PlayerWarnings.NOTIFICATION_TYPE)
            && pushed.getFirst().getTargetPlayerUuid().equals(player.getMinecraftUuid().toString())
            && pushed.getFirst().getData().getFieldsMap().get(PlayerWarnings.REASON).getStringValue().equals("spam")));
    }

    @Test
    void aWarningNamesTheStaffMemberByTheirCurrentName() {
        Server server = TestServers.server("server", "admin@example.com");
        Player player = Player.builder().id("player-id").minecraftUuid(UUID.randomUUID()).build();
        when(playerRepository.findByMinecraftUuid(player.getMinecraftUuid().toString())).thenReturn(Optional.of(player));
        when(issuerNameResolver.resolve("staff-1", null, server)).thenReturn("Moderator");

        minecraftPlayerService.createNote(server, player.getMinecraftUuid().toString(), PlayerNoteKind.WARNING, "spam",
            "Spoofed", MinecraftIssuer.of("staff-1", false));

        verify(playerRepository).addNotification(eq("player-id"),
            argThat(notice -> "Moderator".equals(notice.data().get(PlayerWarnings.ISSUER))));
    }

    @Test
    void aNoteRefreshesThePlayerWindowAndNotifiesNobody() {
        Server server = TestServers.server("server", "admin@example.com");
        Player player = Player.builder().id("player-id").minecraftUuid(UUID.randomUUID()).build();
        when(playerRepository.findByMinecraftUuid(player.getMinecraftUuid().toString())).thenReturn(Optional.of(player));

        minecraftPlayerService.createNote(
            server, player.getMinecraftUuid().toString(), PlayerNoteKind.NOTE, "spam", "Console", CONSOLE);

        verify(playerRepository, never()).addNotification(any(), any());
        verify(realtimeEventPublisher).invalidatePanel(
            server, PanelResource.PANEL_RESOURCE_PLAYERS, player.getMinecraftUuid().toString());
        verifyNoMoreInteractions(realtimeEventPublisher);
    }

    @Test
    void aWarningIsStoredAsItsOwnKindWithTheTextAsTyped() {
        Server server = TestServers.server("server", "admin@example.com");
        Player player = Player.builder().id("player-id").minecraftUuid(UUID.randomUUID()).build();
        when(playerRepository.findByMinecraftUuid(player.getMinecraftUuid().toString())).thenReturn(Optional.of(player));

        minecraftPlayerService.createNote(
            server, player.getMinecraftUuid().toString(), PlayerNoteKind.WARNING, "spam", "Moderator", CONSOLE);

        verify(playerRepository).addNote(eq("player-id"),
            argThat(note -> note.getText().equals("spam") && note.getKind() == PlayerNoteKind.WARNING));
    }

    @Test
    void aNoteMayStartLikeAWarningAndStaysANote() {
        Server server = TestServers.server("server", "admin@example.com");
        Player player = Player.builder().id("player-id").minecraftUuid(UUID.randomUUID()).build();
        when(playerRepository.findByMinecraftUuid(player.getMinecraftUuid().toString())).thenReturn(Optional.of(player));

        minecraftPlayerService.createNote(
            server, player.getMinecraftUuid().toString(), PlayerNoteKind.NOTE, "WARNING: spam", "Moderator", CONSOLE);

        verify(playerRepository).addNote(eq("player-id"),
            argThat(note -> note.getText().equals("WARNING: spam") && note.getKind() == PlayerNoteKind.NOTE));
    }

    @Test
    void createNoteAppendsOneNote() {
        Server server = TestServers.server("server", "admin@example.com");
        Player player = Player.builder()
            .id("player-id")
            .minecraftUuid(UUID.randomUUID())
            .build();

        when(playerRepository.findByMinecraftUuid(player.getMinecraftUuid().toString())).thenReturn(Optional.of(player));

        CreateNoteResult response = minecraftPlayerService.createNote(
            server,
            player.getMinecraftUuid().toString(),
            PlayerNoteKind.NOTE,
            "Test note",
            "Moderator",
            CONSOLE
        );

        assertEquals(new CreateNoteResult.Created("Note added"), response);
        verify(playerRepository).addNote(eq("player-id"),
            argThat(note -> note.getText().equals("Test note") && note.getDate().equals(NOW) && note.getKind() == PlayerNoteKind.NOTE));
    }

    @Test
    void acknowledgeNotificationsRemovesOnlyRequestedNotificationIds() {
        Server server = TestServers.server("server", "admin@example.com");
        UUID playerUuid = UUID.randomUUID();
        Player player = Player.builder().id("player-id").minecraftUuid(playerUuid).build();
        when(playerRepository.findByMinecraftUuid(playerUuid.toString())).thenReturn(Optional.of(player));
        when(playerRepository.acknowledgeNotifications("player-id", List.of("notif-1"))).thenReturn(1);

        AcknowledgeResult response = minecraftPlayerService.acknowledgeNotifications(
            server,
            new AcknowledgeNotificationsRequest(playerUuid.toString(), List.of("notif-1"), null)
        );

        assertEquals(new AcknowledgeResult("Acknowledged 1 notification(s)"), response);
        verify(playerRepository).acknowledgeNotifications("player-id", List.of("notif-1"));
    }

    @Test
    void playerReportsComeFromTheSameReportListingAsTheReportsRoute() {
        Server server = TestServers.server("server", "admin@example.com");
        when(minecraftTicketService.reportsAgainst(NORMALISED, 50)).thenReturn(List.of());

        minecraftPlayerService.getPlayerReports(server, NORMALISED);

        verify(minecraftTicketService).reportsAgainst(NORMALISED, 50);
    }

    @Test
    void updateServerLowercasesUuidBeforeQueryingPlayerRepository() {
        Server server = TestServers.server("server", "admin@example.com");

        minecraftPlayerService.updateServer(server, "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE", "lobby");

        verify(playerRepository).updateLastServer(NORMALISED, "lobby");
    }

    @Test
    void pardonPlayerLeavesARolledBackUnstartedPunishmentAlone() {
        Server server = TestServers.server("server", "admin@example.com");
        Punishment rolledBack = new Punishment();
        rolledBack.setId("rolled-back");
        rolledBack.setTypeOrdinal(2);
        rolledBack.data().setStatus(PunishmentStatus.UNSTARTED);
        rolledBack.getModifications().add(new PunishmentModification(
            "modification", PunishmentModificationType.ROLLBACK.name(), NOW, "Admin", null, "", null, null, null));
        Player player = Player.builder().id("player-id").minecraftUuid(UUID.fromString(NORMALISED))
            .punishments(List.of(rolledBack)).build();
        when(playerService.findBestByUsername("Steve", PlayerParts.PUNISHMENTS)).thenReturn(Optional.of(player));

        PardonResult result = minecraftPlayerService.pardonPlayer(server, "Steve", null, "Mod", CONSOLE, null);

        assertEquals(new PardonResult.Pardoned(false, 0, "No punishments found to pardon"), result);
        verifyNoInteractions(punishmentLifecycleService);
    }

    @Test
    void getPlayerPunishmentsLowercasesUuidBeforeQueryingPlayerRepository() {
        Server server = TestServers.server("server", "admin@example.com");
        when(playerRepository.findByMinecraftUuid(NORMALISED, PlayerParts.PUNISHMENTS))
            .thenReturn(Optional.empty());

        minecraftPlayerService.getPlayerPunishments(server, "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE", 1, 10);

        verify(playerRepository).findByMinecraftUuid(NORMALISED, PlayerParts.PUNISHMENTS);
    }

    @Test
    void thePaginatedHistoryCarriesTheServerComputedAccountState() {
        Server server = TestServers.server("server", "admin@example.com");
        Punishment expired = ban("expired", NOW.minusSeconds(7200));
        Punishment running = ban("running", NOW.minusSeconds(60));
        Instant expiredAt = NOW.minusSeconds(3600);
        Instant runsUntil = NOW.plusSeconds(3600);
        when(statusCalculator.isPunishmentActive(expired)).thenReturn(false);
        when(statusCalculator.getEffectiveExpiry(expired)).thenReturn(expiredAt);
        when(statusCalculator.isPunishmentActive(running)).thenReturn(true);
        when(statusCalculator.getEffectiveExpiry(running)).thenReturn(runsUntil);
        Player player = Player.builder().id("player-id").minecraftUuid(UUID.fromString(NORMALISED))
            .punishments(List.of(expired, running)).build();
        when(playerRepository.findByMinecraftUuid(NORMALISED, PlayerParts.PUNISHMENTS)).thenReturn(Optional.of(player));

        PaginatedPunishmentsResult result = minecraftPlayerService.getPlayerPunishments(server, NORMALISED, 1, 10);

        List<PunishmentView> views = ((PaginatedPunishmentsResult.Found) result).punishments();
        assertEquals(List.of("running", "expired"), views.stream().map(PunishmentView::id).toList());
        assertEquals(new PunishmentStanding(true, runsUntil, false, MuteStanding.NONE), views.get(0).standing());
        assertEquals(new PunishmentStanding(false, expiredAt, false, MuteStanding.NONE), views.get(1).standing());
        assertEquals(runsUntil.toEpochMilli(), views.get(0).releasedData().get("expires"));
    }

    @Test
    void theNotesPageNamesItsIssuersThroughTheResolverForThatPageOnly() {
        Server server = TestServers.server("server", "admin@example.com");
        NoteEntry newest = staffNote("newest", NOW);
        NoteEntry middle = staffNote("middle", NOW.minusSeconds(60));
        NoteEntry oldest = staffNote("oldest", NOW.minusSeconds(120));
        Player player = Player.builder().id("player-id").minecraftUuid(UUID.fromString(NORMALISED))
            .notes(List.of(middle, oldest, newest)).build();
        when(playerRepository.findByMinecraftUuid(NORMALISED, PlayerParts.NOTES)).thenReturn(Optional.of(player));
        when(issuerNameResolver.withIssuerNames(server, List.of(oldest))).thenReturn(List.of(oldest.withIssuerName("Admin")));

        PaginatedNotesResult.Found found =
            (PaginatedNotesResult.Found) minecraftPlayerService.getPlayerNotes(server, NORMALISED, 2, 2);

        assertEquals(3, found.totalCount());
        assertEquals(List.of(new PlayerNoteView("oldest", "oldest", NOW.minusSeconds(120), "Admin", "staff-1",
            PlayerNoteKind.WARNING)), found.notes());
    }

    private static NoteEntry staffNote(String id, Instant date) {
        return NoteEntry.builder().id(id).text(id).date(date).issuerId("staff-1").kind(PlayerNoteKind.WARNING).build();
    }

    private static Punishment ban(String id, Instant issued) {
        Punishment punishment = new Punishment();
        punishment.setId(id);
        punishment.setTypeOrdinal(2);
        punishment.setIssued(issued);
        punishment.setStarted(issued);
        return punishment;
    }
}
