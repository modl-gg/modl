package gg.modl.backend.player.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.player.address.AddressSharers;
import gg.modl.backend.player.address.LinkedAccountsResult;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerDataKeys;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.dto.response.PlayerAccountView;
import gg.modl.backend.player.dto.response.PlayerFetchResult;
import gg.modl.backend.player.dto.response.PlayerLookupResult;
import gg.modl.backend.player.dto.response.PlayerLookupView;
import gg.modl.backend.player.dto.response.PlayerNoteView;
import gg.modl.backend.player.dto.response.PlayerProfileResult;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.MojangApiService.MojangProfile;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.dto.response.PunishmentView;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeLookup;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.type.TestPunishmentTypes;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.TicketSummary;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlayerLookupServiceTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final PlayerLookupFixture fixture = new PlayerLookupFixture();
    private final PlayerLookupService service = fixture.service;
    private final PlayerRepository playerRepository = fixture.playerRepository;
    private final PunishmentTypeService punishmentTypeService = fixture.punishmentTypeService;
    private final Server server = fixture.server;

    @Test
    void getPlayerByUuidLowercasesUuidBeforeQueryingPlayerRepository() {
        when(playerRepository.findByMinecraftUuid("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", PlayerLookupFixture.PROFILE_PARTS))
            .thenReturn(Optional.empty());

        service.getPlayerByUuid(server, "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE", null, null);

        verify(playerRepository).findByMinecraftUuid("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", PlayerLookupFixture.PROFILE_PARTS);
    }

    @Test
    void toPlayerProfileAppliesLimitsToEmbeddedCollectionsAndKeepsTotals() {
        Player player = Player.builder()
            .id("player-id")
            .minecraftUuid(UUID.randomUUID())
            .usernames(List.of(new UsernameEntry("Byteful", Instant.ofEpochMilli(1_000L))))
            .notes(List.of(
                note("note-1", 1_000L),
                note("note-2", 2_000L),
                note("note-3", 3_000L),
                note("note-4", 4_000L)
            ))
            .punishments(List.of(
                punishment("punishment-1", 1_000L),
                punishment("punishment-2", 2_000L),
                punishment("punishment-3", 3_000L),
                punishment("punishment-4", 4_000L),
                punishment("punishment-5", 5_000L)
            ))
            .data(new HashMap<>())
            .build();

        PlayerAccountView profile = service.toPlayerProfile(server, player, TestPunishmentTypes.lookupOf(List.of()), 3, 2);

        assertEquals(List.of("punishment-5", "punishment-4", "punishment-3"),
            profile.punishments().stream().map(PunishmentView::id).toList());
        assertEquals(List.of("note-4", "note-3"), profile.notes().stream().map(PlayerNoteView::id).toList());
        assertEquals(5, profile.punishmentCount());
        assertEquals(4, profile.noteCount());
        assertEquals(PlayerNoteKind.WARNING, profile.notes().getFirst().kind());
    }

    @Test
    void lookupListsEveryNameButTheCurrentOneAndNamesDeletedTypes() {
        Player player = Player.builder()
            .id("player-id")
            .minecraftUuid(UUID.randomUUID())
            .usernames(List.of(
                new UsernameEntry("First", Instant.ofEpochMilli(1_000L)),
                new UsernameEntry("Second", Instant.ofEpochMilli(2_000L)),
                new UsernameEntry("Current", Instant.ofEpochMilli(3_000L))))
            .punishments(List.of(punishment("punishment-1", 4_000L)))
            .build();
        fixture.findsByName(player);
        when(punishmentTypeService.getPunishmentTypeName(server, 1)).thenReturn("Griefing (deleted)");

        PlayerLookupView data = ((PlayerLookupResult.Found) service.lookupPlayer(server, "Current", false)).data();

        assertEquals(List.of("First", "Second"), data.previousUsernames());
        assertEquals("Griefing (deleted)", data.recentPunishments().getFirst().type());
    }

    @Test
    void lookupListsThePlayersTicketsFromTheSameRuleAsThePanel() {
        UUID uuid = UUID.randomUUID();
        Player player = Player.builder()
            .id("player-id")
            .minecraftUuid(uuid)
            .usernames(List.of(new UsernameEntry("Current", Instant.ofEpochMilli(1_000L))))
            .punishments(List.of())
            .build();
        TicketSummary support = TicketSummary.builder()
            .id("SUPPORT-1")
            .type(TicketCategory.SUPPORT)
            .status(TicketStatus.CLOSED)
            .createdAt(Instant.ofEpochMilli(2_000L))
            .updatedAt(Instant.ofEpochMilli(2_500L))
            .build();
        fixture.findsByName(player);
        when(fixture.ticketRepository.findByPlayer(uuid.toString())).thenReturn(List.of(PlayerLookupFixture.chatReport(), support));

        PlayerLookupView data = ((PlayerLookupResult.Found) service.lookupPlayer(server, "Current", false)).data();

        assertEquals(List.of(
                new PlayerLookupView.RecentTicket("CHAT-1", "Chat report", "chat", "open",
                    Instant.ofEpochMilli(3_000L), Instant.ofEpochMilli(4_000L)),
                new PlayerLookupView.RecentTicket("SUPPORT-1", null, "support", "closed",
                    Instant.ofEpochMilli(2_000L), Instant.ofEpochMilli(2_500L))),
            data.recentTickets());
    }

    @Test
    void lookupReportsTheLatestLoginAsLastSeen() {
        Instant recentLogin = NOW.minusSeconds(60);
        Player player = Player.builder()
            .id("player-id")
            .minecraftUuid(UUID.randomUUID())
            .usernames(List.of(new UsernameEntry("Current", Instant.ofEpochMilli(1_000L))))
            .punishments(List.of())
            .data(new HashMap<>(Map.of(
                PlayerDataKeys.LAST_LOGIN, recentLogin,
                PlayerDataKeys.LAST_LOGOUT, NOW.minusSeconds(3_600))))
            .build();
        fixture.findsByName(player);

        PlayerLookupView data = ((PlayerLookupResult.Found) service.lookupPlayer(server, "Current", false)).data();

        assertEquals(recentLogin, data.lastSeen());
    }

    @Test
    void lookupNamesTheStaffIssuerOfARecentPunishment() {
        Punishment staffIssued = new Punishment(
            "staff-issued", 1, null, "staff-1", PunishmentIssuerKind.STAFF, Instant.ofEpochMilli(4_000L), null,
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new HashMap<>());
        Player player = Player.builder()
            .id("player-id")
            .minecraftUuid(UUID.randomUUID())
            .usernames(List.of(new UsernameEntry("Current", Instant.ofEpochMilli(1_000L))))
            .punishments(List.of(staffIssued))
            .build();
        fixture.findsByName(player);
        when(fixture.issuerNameResolver.resolveForPunishments(server, player.getPunishments()))
            .thenReturn(Map.of("staff-1", "Moderator"));

        PlayerLookupView data = ((PlayerLookupResult.Found) service.lookupPlayer(server, "Current", false)).data();

        assertEquals("Moderator", data.recentPunishments().getFirst().issuer());
    }

    @Test
    void aRenamedPlayerIsLookedUpWithPunishmentsAndTicketsByTheNewName() {
        renamedTo("NewName", PlayerLookupFixture.everyKindOfPlayer());

        PlayerLookupResult.Found found = (PlayerLookupResult.Found) service.lookupPlayer(server, "NewName", true);

        assertEquals("Player found", found.message());
        assertEquals("Current", found.data().currentUsername());
        assertEquals(4, found.data().punishmentStats().totalPunishments());
        assertEquals(List.of("CHAT-1"), found.data().recentTickets().stream().map(PlayerLookupView.RecentTicket::id).toList());
    }

    @Test
    void aRenamedPlayerIsFetchedWithPunishmentsAndNotesByTheNewName() {
        renamedTo("NewName", PlayerLookupFixture.everyKindOfPlayer());

        PlayerFetchResult.Found found = (PlayerFetchResult.Found) service.getPlayerByUsername(server, "NewName", true);

        assertEquals("Player found", found.message());
        assertEquals("player-id", found.player().id());
        assertEquals(4, found.player().punishments().size());
        assertEquals(List.of("note-1"), found.player().notes().stream().map(PlayerNoteView::id).toList());
    }

    @Test
    void aRenamedPlayersProfileIsFoundByTheNewName() {
        renamedTo("NewName", PlayerLookupFixture.everyKindOfPlayer());

        PlayerProfileResult.Found found = (PlayerProfileResult.Found) service.lookupProfile(server, "NewName", true, null, null);

        assertEquals("player-id", found.profile().id());
        assertEquals(4, found.profile().punishments().size());
        assertEquals(List.of("note-1"), found.profile().notes().stream().map(PlayerNoteView::id).toList());
    }

    @Test
    void anUnknownUuidStillGivesTheBlankMojangView() {
        String uuid = PlayerLookupFixture.PLAYER_UUID.toString();
        when(fixture.mojang.lookupByUuid(uuid))
            .thenReturn(Optional.of(new MojangProfile("Fresh", PlayerLookupFixture.PLAYER_UUID)));

        PlayerLookupResult.Found looked = (PlayerLookupResult.Found) service.lookupPlayer(server, uuid, true);
        PlayerFetchResult.Found fetched = (PlayerFetchResult.Found) service.getPlayerByMinecraftUuid(server, uuid, true);

        assertEquals(PlayerLookupView.unknown(uuid, "Fresh"), looked.data());
        assertEquals("Player found via Mojang", fetched.message());
        assertInstanceOf(PlayerProfileResult.NotFound.class, service.lookupProfile(server, uuid, true, null, null));
    }

    @Test
    void mojangIsNotAskedWhenItIsOffOrThePlayerIsStored() {
        assertInstanceOf(PlayerLookupResult.NotFound.class, service.lookupPlayer(server, "Unknown", false));
        assertInstanceOf(PlayerFetchResult.NotFound.class, service.getPlayerByUsername(server, "Unknown", false));
        assertInstanceOf(PlayerProfileResult.NotFound.class, service.lookupProfile(server, "Unknown", false, null, null));

        fixture.stores(PlayerLookupFixture.everyKindOfPlayer());
        assertInstanceOf(PlayerLookupResult.Found.class, service.lookupPlayer(server, "Current", true));

        verifyNoInteractions(fixture.mojang);
    }

    private void renamedTo(String newName, Player player) {
        fixture.stores(player);
        when(fixture.playerService.findBestByUsername(eq(newName), any(PlayerParts[].class))).thenReturn(Optional.empty());
        when(playerRepository.findByMinecraftUuid(eq(PlayerLookupFixture.PLAYER_UUID.toString()), any(PlayerParts[].class)))
            .thenReturn(Optional.of(player));
        when(fixture.mojang.lookupByUsername(newName))
            .thenReturn(Optional.of(new MojangProfile(newName, PlayerLookupFixture.PLAYER_UUID)));
    }

    @Test
    void linkedAccountsLoadFullProfilesOnlyForTheRequestedPage() {
        UUID uuid = UUID.randomUUID();
        Player player = Player.builder().id("self").minecraftUuid(uuid).build();
        Player first = Player.builder().id("first").minecraftUuid(UUID.randomUUID()).build();
        Player second = Player.builder().id("second").minecraftUuid(UUID.randomUUID()).build();
        when(playerRepository.findByMinecraftUuid(uuid.toString(), PlayerParts.LINKS))
            .thenReturn(Optional.of(player));
        when(fixture.accountLinkingService.linkableAddresses("self")).thenReturn(List.of("203.0.113.7"));
        when(playerRepository.findRecentByIps(List.of("203.0.113.7"), "self", 20))
            .thenReturn(new AddressSharers(List.of(first, second), true));
        when(playerRepository.findByIds(List.of("second"), PlayerLookupFixture.PROFILE_PARTS)).thenReturn(List.of(second));

        LinkedAccountsResult.Found found =
            (LinkedAccountsResult.Found) service.getLinkedAccounts(server, uuid.toString(), 2, 1);

        assertEquals(2, found.totalCount().intValue());
        assertTrue(found.truncated());
        assertEquals("second", found.linkedAccounts().getFirst().id());
        verify(playerRepository).findByIds(List.of("second"), PlayerLookupFixture.PROFILE_PARTS);
    }

    @Test
    void linkedAccountsListOnlyStoredLinksWhenNoAddressIsLinkable() {
        UUID uuid = UUID.randomUUID();
        UUID storedUuid = UUID.randomUUID();
        Player player = Player.builder().id("self").minecraftUuid(uuid)
            .data(new HashMap<>(Map.of(PlayerDataKeys.LINKED_ACCOUNTS, List.of(storedUuid.toString())))).build();
        Player stored = Player.builder().id("stored").minecraftUuid(storedUuid).build();
        when(playerRepository.findByMinecraftUuid(uuid.toString(), PlayerParts.LINKS)).thenReturn(Optional.of(player));
        when(fixture.accountLinkingService.linkableAddresses("self")).thenReturn(List.of());
        when(playerRepository.findByMinecraftUuids(List.of(storedUuid.toString()))).thenReturn(List.of(stored));
        when(playerRepository.findByIds(List.of("stored"), PlayerLookupFixture.PROFILE_PARTS)).thenReturn(List.of(stored));

        LinkedAccountsResult.Found found =
            (LinkedAccountsResult.Found) service.getLinkedAccounts(server, uuid.toString(), null, null);

        assertEquals(List.of("stored"), found.linkedAccounts().stream().map(PlayerAccountView::id).toList());
        assertFalse(found.truncated());
        verify(playerRepository, never()).findRecentByIps(any(), any(), anyInt());
    }

    @Test
    void profileCarriesTheEnforcementStateTheModificationsAndDeletedTypeNames() {
        Punishment enforced = punishment("enforced", 3_000L);
        Punishment pardoned = endedBy(punishment("pardoned", 2_000L), PunishmentModificationType.MANUAL_PARDON);
        Punishment rolledBack = endedBy(punishment("rolled-back", 1_000L), PunishmentModificationType.ROLLBACK);
        rolledBack.data().asMap().put("active", true);
        Player player = Player.builder()
            .id("player-id")
            .minecraftUuid(UUID.randomUUID())
            .punishments(List.of(enforced, pardoned, rolledBack))
            .build();
        when(punishmentTypeService.getPunishmentTypeName(server, 1)).thenReturn("Griefing (deleted)");

        List<PunishmentView> views =
            service.toPlayerProfile(server, player, PunishmentTypeLookup.of(server, punishmentTypeService), 3, null)
                .punishments();
        assertEquals(List.of("enforced", "pardoned", "rolled-back"), views.stream().map(PunishmentView::id).toList());
        assertEquals(List.of(true, false, false),
            views.stream().map(view -> view.standing().active()).toList());
        assertEquals(true, views.get(2).data().get("active"));
        assertEquals(false, views.get(2).releasedData().get("active"));
        assertEquals("ROLLBACK", views.get(2).modifications().getFirst().type());
        assertEquals("Griefing (deleted)", views.getFirst().type());
    }

    @Test
    void profileCarriesTheDisplayExpiryAndAppealabilityFromOneTypeSnapshot() {
        Punishment timed = punishment("timed", 2_000L);
        timed.setStarted(NOW);
        timed.data().setDuration(60_000L);
        Punishment permanent = punishment("permanent", 1_000L);
        permanent.setTypeOrdinal(2);
        permanent.data().asMap().put("expires", 1L);
        Player player = Player.builder()
            .id("player-id")
            .minecraftUuid(UUID.randomUUID())
            .punishments(List.of(timed, permanent))
            .build();
        when(punishmentTypeService.getPunishmentTypes(server))
            .thenReturn(List.of(PunishmentType.builder().ordinal(1).name("Mute").appealable(true).build()));

        List<PunishmentView> views =
            service.toPlayerProfile(server, player, PunishmentTypeLookup.of(server, punishmentTypeService)).punishments();
        assertEquals(NOW.plusMillis(60_000L), views.getFirst().standing().expires());
        assertTrue(views.getFirst().standing().appealable());
        assertEquals(null, views.get(1).standing().expires());
        assertFalse(views.get(1).standing().appealable());
        assertFalse(views.get(1).releasedData().containsKey("expires"));
        verify(punishmentTypeService).getPunishmentTypes(server);
        verify(punishmentTypeService, never()).isAppealable(server, 1);
    }

    private static Punishment endedBy(Punishment punishment, PunishmentModificationType type) {
        punishment.getModifications().add(new PunishmentModification(
            "modification", type.name(), NOW, "Mod", null, "", null, null, null));
        return punishment;
    }

    private NoteEntry note(String id, long dateMillis) {
        return NoteEntry.builder()
            .id(id)
            .text(id + " text")
            .date(Instant.ofEpochMilli(dateMillis))
            .issuerName("Mod")
            .kind(PlayerNoteKind.WARNING)
            .build();
    }

    private Punishment punishment(String id, long issuedMillis) {
        return new Punishment(
            id,
            1,
            "Mod",
            null,
            PunishmentIssuerKind.STAFF,
            Instant.ofEpochMilli(issuedMillis),
            null,
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>(),
            new HashMap<>()
        );
    }
}
