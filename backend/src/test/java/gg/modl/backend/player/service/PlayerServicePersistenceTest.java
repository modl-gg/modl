package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.player.address.AccountLinkingService;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.IPEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerDataKeys;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.enforcement.OffenderLevel;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.service.PunishmentQueryService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.proto.modl.v1.PanelResource;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PlayerServicePersistenceTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID PLAYER_UUID = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Mock
    private PlayerRepository playerRepository;

    @Mock
    private PlayerStatusCalculator statusCalculator;

    @Mock
    private AccountLinkingService accountLinking;

    @Mock
    private RealtimeEventPublisher realtimePublisher;

    @Mock
    private PunishmentQueryService punishmentQueryService;

    @Mock
    private StaffRepository staffRepository;

    @Mock
    private Server server;

    private PlayerService playerService;

    @BeforeEach
    void setUp() {
        playerService = new PlayerService(playerRepository, statusCalculator,
            new PlayerNotes(playerRepository, new ImmediateUnitOfWork(), realtimePublisher), punishmentQueryService,
            new IssuerNameResolver(staffRepository), accountLinking, new MutableClock(NOW));
    }

    @Test
    void playerDetailsMarkCrowdedAddressesWithoutShowingThem() {
        Player player = Player.builder()
            .id("player-id")
            .minecraftUuid(PLAYER_UUID)
            .ipAddresses(List.of(
                IPEntry.builder().ipAddress("203.0.113.7").firstLogin(NOW).build(),
                IPEntry.builder().ipAddress("203.0.113.8").firstLogin(NOW).build()))
            .build();
        when(playerRepository.findByMinecraftUuid(PLAYER_UUID.toString(), PlayerParts.values())).thenReturn(Optional.of(player));
        when(accountLinking.crowdedAddresses("player-id")).thenReturn(Set.of("203.0.113.8"));
        when(statusCalculator.calculateStatus(server, player.getPunishments()))
            .thenReturn(new PlayerStatusCalculator.PlayerStatus(OffenderLevel.FIRST, OffenderLevel.FIRST, 0, 0));

        List<IPEntry> addresses = playerService.getPlayerDetails(server, PLAYER_UUID).ipAddresses();

        assertThat(addresses).extracting(IPEntry::isCrowded).containsExactly(false, true);
        assertThat(addresses).extracting(IPEntry::getIpAddress).containsOnlyNulls();
    }

    @Test
    void playerDetailsNameEachNoteIssuerByTheirCurrentStaffUsername() {
        Player player = Player.builder()
            .id("player-id")
            .minecraftUuid(PLAYER_UUID)
            .notes(List.of(
                note("in-game", null, "staff-1", PlayerNoteKind.WARNING),
                note("console", "Console", null, PlayerNoteKind.WARNING),
                note("renamed", "OldName", "staff-1", PlayerNoteKind.NOTE),
                note("removed", "Departed", "staff-gone", PlayerNoteKind.NOTE),
                note("removed-unnamed", null, "staff-gone-unnamed", PlayerNoteKind.WARNING),
                note("unattributed", null, null, PlayerNoteKind.NOTE)))
            .build();
        when(playerRepository.findByMinecraftUuid(PLAYER_UUID.toString(), PlayerParts.values()))
            .thenReturn(Optional.of(player));
        when(statusCalculator.calculateStatus(server, player.getPunishments()))
            .thenReturn(new PlayerStatusCalculator.PlayerStatus(OffenderLevel.FIRST, OffenderLevel.FIRST, 0, 0));
        when(staffRepository.findUsernamesByIds(Set.of("staff-1", "staff-gone", "staff-gone-unnamed")))
            .thenReturn(Map.of("staff-1", "Admin"));

        Map<String, String> issuers = new HashMap<>();
        playerService.getPlayerDetails(server, PLAYER_UUID).notes()
            .forEach(note -> issuers.put(note.getId(), note.getIssuerName()));

        assertEquals("Admin", issuers.get("in-game"));
        assertEquals("Console", issuers.get("console"));
        assertEquals("Admin", issuers.get("renamed"));
        assertEquals("Departed", issuers.get("removed"));
        assertEquals(AuditActor.UNKNOWN_STAFF, issuers.get("removed-unnamed"));
        assertNull(issuers.get("unattributed"));
        assertNull(player.getNotes().getFirst().getIssuerName());
    }

    @Test
    void anImportedPlayerWithoutAFirstJoinShowsWhenTheyWereFirstSeen() {
        Instant firstSeen = Instant.parse("2021-05-01T00:00:00Z");
        Player imported = Player.builder().id("player-id").minecraftUuid(PLAYER_UUID).data(Map.of(PlayerDataKeys.LAST_SERVER, "survival"))
            .build();
        detailsOf(imported);
        when(playerRepository.firstSeenAt("player-id")).thenReturn(Optional.of(firstSeen));

        Map<String, Object> data = playerService.getPlayerDetails(server, PLAYER_UUID).data();

        assertEquals(Map.of(PlayerDataKeys.LAST_SERVER, "survival", PlayerDataKeys.FIRST_JOIN, firstSeen), data);
    }

    @Test
    void aPlayerNeverSeenHasNoFirstJoin() {
        detailsOf(Player.builder().id("player-id").minecraftUuid(PLAYER_UUID).build());

        Map<String, Object> data = playerService.getPlayerDetails(server, PLAYER_UUID).data();

        assertTrue(data == null || !data.containsKey(PlayerDataKeys.FIRST_JOIN));
    }

    @Test
    void playerDetailsListTheNewestNoteFirst() {
        detailsOf(playerWithNotes(List.of(noteAt("older", NOW.minusSeconds(60)), noteAt("undated", null), noteAt("newer", NOW))));

        assertEquals(List.of("newer", "older", "undated"), shownNoteIds());
    }

    @Test
    void playerDetailsKeepTheHundredNewestNotes() {
        detailsOf(playerWithNotes(IntStream.rangeClosed(0, 100)
            .mapToObj(second -> noteAt("note-" + second, NOW.plusSeconds(second)))
            .toList()));

        assertEquals(IntStream.rangeClosed(1, 100).mapToObj(index -> "note-" + (101 - index)).toList(), shownNoteIds());
    }

    private List<String> shownNoteIds() {
        return playerService.getPlayerDetails(server, PLAYER_UUID).notes().stream().map(NoteEntry::getId).toList();
    }

    private static Player playerWithNotes(List<NoteEntry> notes) {
        return Player.builder().id("player-id").minecraftUuid(PLAYER_UUID).notes(notes).build();
    }

    private static NoteEntry noteAt(String id, @Nullable Instant date) {
        return NoteEntry.builder().id(id).text(id).date(date).kind(PlayerNoteKind.NOTE).build();
    }

    private void detailsOf(Player player) {
        when(playerRepository.findByMinecraftUuid(PLAYER_UUID.toString(), PlayerParts.values())).thenReturn(Optional.of(player));
        when(statusCalculator.calculateStatus(server, player.getPunishments()))
            .thenReturn(new PlayerStatusCalculator.PlayerStatus(OffenderLevel.FIRST, OffenderLevel.FIRST, 0, 0));
    }

    private static NoteEntry note(String id, String issuerName, String issuerId, PlayerNoteKind kind) {
        return NoteEntry.builder()
            .id(id)
            .text(id)
            .date(NOW)
            .issuerName(issuerName)
            .issuerId(issuerId)
            .kind(kind)
            .build();
    }

    @Test
    void aPanelNoteIsAlwaysANoteWhateverItsText() {
        Player player = Player.builder().id("player-id").minecraftUuid(PLAYER_UUID).build();
        when(playerRepository.findByMinecraftUuid(PLAYER_UUID.toString())).thenReturn(Optional.of(player));

        playerService.addNote(server, PLAYER_UUID, "WARNING: spam", "Moderator", null);

        ArgumentCaptor<NoteEntry> note = ArgumentCaptor.forClass(NoteEntry.class);
        verify(playerRepository).addNote(eq("player-id"), note.capture());
        assertEquals("WARNING: spam", note.getValue().getText());
        assertEquals(PlayerNoteKind.NOTE, note.getValue().getKind());
    }

    @Test
    void addNoteAppendsByTheInternalId() {
        Player player = Player.builder().id("player-id").minecraftUuid(PLAYER_UUID).build();
        when(playerRepository.findByMinecraftUuid(PLAYER_UUID.toString())).thenReturn(Optional.of(player));

        playerService.addNote(server, PLAYER_UUID, "watch", "Moderator", null);

        ArgumentCaptor<NoteEntry> note = ArgumentCaptor.forClass(NoteEntry.class);
        verify(playerRepository).addNote(eq("player-id"), note.capture());
        assertEquals("watch", note.getValue().getText());
        assertEquals(NOW, note.getValue().getDate());
        InOrder order = inOrder(playerRepository, realtimePublisher);
        order.verify(playerRepository).addNote(eq("player-id"), any(NoteEntry.class));
        order.verify(realtimePublisher)
            .invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, PLAYER_UUID.toString());
    }

    @Test
    void addNoteOfAnUnknownPlayerIsNotFoundAndAnnouncesNothing() {
        when(playerRepository.findByMinecraftUuid(PLAYER_UUID.toString())).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
            () -> playerService.addNote(server, PLAYER_UUID, "watch", "Moderator", null));

        verifyNoInteractions(realtimePublisher);
    }
}
