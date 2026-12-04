package gg.modl.backend.player.service;

import gg.modl.backend.support.TestServers;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.iplookup.service.AddressForwardingMonitor;
import gg.modl.backend.iplookup.service.IpLookupService;
import gg.modl.backend.player.PlayerService;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentModification;
import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import gg.modl.backend.player.data.punishment.PunishmentStatus;
import gg.modl.backend.player.dto.request.AcknowledgeNotificationsRequest;
import gg.modl.backend.player.dto.response.AcknowledgeResult;
import gg.modl.backend.player.dto.response.CreateNoteResult;
import gg.modl.backend.player.dto.response.PaginatedNotesResult;
import gg.modl.backend.player.dto.response.PaginatedPunishmentsResult;
import gg.modl.backend.player.dto.response.PardonResult;
import gg.modl.backend.player.dto.response.PunishmentView;
import gg.modl.backend.player.repository.PlayerNotification;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.proto.modl.v1.PanelResource;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MinecraftPlayerServiceTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final MinecraftIssuer CONSOLE = MinecraftIssuer.of(null, true);
    private static final String NORMALISED = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

    @Mock
    private PlayerService playerService;

    @Mock
    private PlayerRepository playerRepository;

    @Mock
    private PunishmentRepository punishmentRepository;

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private PlayerStatusCalculator statusCalculator;

    @Mock
    private PunishmentTypeService punishmentTypeService;

    @Mock
    private PunishmentLifecycleService punishmentLifecycleService;

    @Mock
    private AccountLinkingService accountLinkingService;

    @Mock
    private IssuerNameResolver issuerNameResolver;

    @Mock
    private IpLookupService ipLookupService;

    @Mock
    private AddressForwardingMonitor forwardingMonitor;

    @Mock
    private MinecraftIssuerAuthorizer issuerAuthorizer;

    @Mock
    private PublicUrls publicUrls;

    @Mock
    private RealtimeEventPublisher realtimeEventPublisher;

    private final DirectUnitOfWork unitOfWork = new DirectUnitOfWork();

    private MinecraftPlayerService minecraftPlayerService;

    @BeforeEach
    void setUp() {
        minecraftPlayerService = new MinecraftPlayerService(
            playerService,
            playerRepository,
            punishmentRepository,
            ticketRepository,
            statusCalculator,
            punishmentTypeService,
            punishmentLifecycleService,
            accountLinkingService,
            issuerNameResolver,
            ipLookupService,
            forwardingMonitor,
            issuerAuthorizer,
            new MutableClock(NOW),
            new PlayerNotificationLinks(publicUrls),
            new MinecraftPunishmentViews(new PunishmentAccountState(statusCalculator),
                new MinecraftEvidenceLinks(new StoredMediaLinks(mock(ObjectStorage.class)), publicUrls)),
            new PlayerWarnings(playerRepository, unitOfWork, issuerNameResolver, realtimeEventPublisher, new SyncProtoFactory(), new MutableClock(NOW)),
            new PlayerPresence(unitOfWork, playerRepository, realtimeEventPublisher)
        );
    }

    @Test
    void aWarningIsKeptForThePlayerInTheSameWriteAndPushedOnlyAfterItCommits() {
        Server server = TestServers.server("server", "admin@example.com");
        Player player = Player.builder().id("player-id").minecraftUuid(UUID.randomUUID()).build();
        when(playerRepository.findByMinecraftUuid(player.getMinecraftUuid().toString())).thenReturn(Optional.of(player));
        when(issuerNameResolver.resolve(null, "Console", server)).thenReturn("Console");
        doAnswer(invocation -> {
            assertTrue(unitOfWork.inWrite());
            assertTrue(mockingDetails(realtimeEventPublisher).getInvocations().isEmpty());
            return null;
        }).when(playerRepository).addNotification(eq("player-id"), any());

        minecraftPlayerService.createNote(
            server, player.getMinecraftUuid().toString(), PlayerNoteKind.WARNING, "spam", "Console", CONSOLE);

        ArgumentCaptor<PlayerNotification> stored = ArgumentCaptor.forClass(PlayerNotification.class);
        verify(playerRepository).addNotification(eq("player-id"), stored.capture());
        PlayerNotification notice = stored.getValue();
        assertEquals(PlayerWarnings.NOTIFICATION_TYPE, notice.payload().get("type"));
        assertEquals(notice.id(), notice.payload().get("id"));
        assertEquals(player.getMinecraftUuid().toString(), notice.payload().get("targetPlayerUuid"));
        assertEquals(Map.of(PlayerWarnings.ISSUER, "Console", PlayerWarnings.REASON, "spam"), notice.payload().get("data"));
        assertEquals(NOW, notice.createdAt());
        assertEquals(1, unitOfWork.committedWrites());
        verify(realtimeEventPublisher).pushPlayerNotifications(eq(server), argThat(pushed -> pushed.size() == 1
            && pushed.getFirst().getId().equals(notice.id())
            && pushed.getFirst().getType().equals(PlayerWarnings.NOTIFICATION_TYPE)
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
            argThat(notice -> notice.payload().get("data") instanceof Map<?, ?> data
                && "Moderator".equals(data.get(PlayerWarnings.ISSUER))));
    }

    @Test
    void aNoteKeepsNoNotificationForThePlayer() {
        Server server = TestServers.server("server", "admin@example.com");
        Player player = Player.builder().id("player-id").minecraftUuid(UUID.randomUUID()).build();
        when(playerRepository.findByMinecraftUuid(player.getMinecraftUuid().toString())).thenReturn(Optional.of(player));

        minecraftPlayerService.createNote(
            server, player.getMinecraftUuid().toString(), PlayerNoteKind.NOTE, "spam", "Console", CONSOLE);

        verify(playerRepository, never()).addNotification(any(), any());
        verifyNoInteractions(realtimeEventPublisher);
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
    void getPlayerReportsLowercasesUuidBeforeQueryingTicketRepository() {
        Server server = TestServers.server("server", "admin@example.com");
        when(ticketRepository.findReportedPlayerTickets(any(), anyInt())).thenReturn(List.of());

        minecraftPlayerService.getPlayerReports(server, "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE");

        verify(ticketRepository).findReportedPlayerTickets(NORMALISED, 50);
    }

    @Test
    void disconnectLowercasesUuidBeforeQueryingPlayerRepository() {
        Server server = TestServers.server("server", "admin@example.com");

        minecraftPlayerService.disconnect(server, "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE");

        verify(playerRepository).markOffline(NORMALISED, NOW);
    }

    @Test
    void aDisconnectThatEndsTheSessionRefreshesThePlayerWindow() {
        Server server = TestServers.server("server", "admin@example.com");
        when(playerRepository.markOffline(NORMALISED, NOW)).thenReturn(true);

        minecraftPlayerService.disconnect(server, "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE");

        verify(realtimeEventPublisher).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, NORMALISED);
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
        when(playerService.findBestByUsername(server, "Steve", PlayerParts.PUNISHMENTS)).thenReturn(Optional.of(player));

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
        assertEquals(true, views.get(0).data().get(PunishmentAccountState.ACTIVE_DATA_KEY));
        assertEquals(runsUntil.toEpochMilli(), views.get(0).data().get(PunishmentAccountState.EXPIRES_DATA_KEY));
        assertEquals(false, views.get(1).data().get(PunishmentAccountState.ACTIVE_DATA_KEY));
        assertEquals(expiredAt.toEpochMilli(), views.get(1).data().get(PunishmentAccountState.EXPIRES_DATA_KEY));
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
        assertEquals(List.of("oldest"), found.notes().stream().map(note -> note.get("id")).toList());
        assertEquals("Admin", found.notes().getFirst().get("issuerName"));
        assertEquals("staff-1", found.notes().getFirst().get("issuerId"));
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
