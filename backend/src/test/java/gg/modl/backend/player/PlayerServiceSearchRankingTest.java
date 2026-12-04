package gg.modl.backend.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.dto.response.PlayerSearchResult;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.player.service.PlayerStatusCalculator;
import gg.modl.backend.player.service.PunishmentQueryService;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.MutableClock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PlayerServiceSearchRankingTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Mock
    private PlayerRepository playerRepository;

    @Mock
    private PlayerStatusCalculator statusCalculator;

    @Mock
    private RealtimeEventPublisher realtimePublisher;

    @Mock
    private PunishmentQueryService punishmentQueryService;

    @Mock
    private Server server;

    private PlayerService playerService;

    @BeforeEach
    void setUp() {
        playerService = new PlayerService(playerRepository, statusCalculator, realtimePublisher, punishmentQueryService,
            mock(IssuerNameResolver.class), new MutableClock(NOW));
    }

    @Test
    void exactCurrentUsernamePreferredOverPrefixedPartialMatch() {
        UUID javaUuid = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID bedrockUuid = UUID.fromString("22222222-2222-2222-2222-222222222222");

        Player javaPlayer = player(javaUuid, List.of("UrgedRook8642"), null);
        Player bedrockPlayer = player(bedrockUuid, List.of(".UrgedRook8642"), null);

        when(playerRepository.search("UrgedRook8642", 100))
            .thenReturn(List.of(bedrockPlayer, javaPlayer));

        List<PlayerSearchResult> results = playerService.searchPlayers(server, "UrgedRook8642");

        assertEquals(2, results.size());
        assertEquals(javaUuid.toString(), results.get(0).uuid());
        assertEquals("UrgedRook8642", results.get(0).username());
    }

    private static Player player(UUID uuid, List<String> usernames, Instant lastLogin) {
        Player player = Player.builder()
            .id(uuid.toString())
            .minecraftUuid(uuid)
            .usernames(new ArrayList<>())
            .notes(new ArrayList<>())
            .ipAddresses(new ArrayList<>())
            .punishments(new ArrayList<>())
            .data(new HashMap<>())
            .build();

        for (String username : usernames) {
            player.getUsernames().add(new UsernameEntry(username, NOW));
        }
        if (lastLogin != null) {
            player.data().setLastLogin(lastLogin);
        }

        return player;
    }

    @Test
    void historicalExactMatchPreferredOverCurrentPrefixMatch() {
        UUID renamedUuid = UUID.fromString("33333333-3333-3333-3333-333333333333");
        UUID prefixedUuid = UUID.fromString("44444444-4444-4444-4444-444444444444");

        Player renamedPlayer = player(renamedUuid, List.of("Name123", "RenamedPlayer"), null);
        Player prefixedPlayer = player(prefixedUuid, List.of(".Name123"), null);

        when(playerRepository.search("Name123", 100))
            .thenReturn(List.of(prefixedPlayer, renamedPlayer));

        List<PlayerSearchResult> results = playerService.searchPlayers(server, "Name123");

        assertEquals(2, results.size());
        assertEquals(renamedUuid.toString(), results.get(0).uuid());
        assertEquals("RenamedPlayer", results.get(0).username());
    }

    @Test
    void caseInsensitiveExactMatchPreferred() {
        UUID exactUuid = UUID.fromString("55555555-5555-5555-5555-555555555555");
        UUID partialUuid = UUID.fromString("66666666-6666-6666-6666-666666666666");

        Player exactPlayer = player(exactUuid, List.of("NAME123"), null);
        Player partialPlayer = player(partialUuid, List.of(".name123"), null);

        when(playerRepository.search("name123", 100))
            .thenReturn(List.of(partialPlayer, exactPlayer));

        List<PlayerSearchResult> results = playerService.searchPlayers(server, "name123");

        assertEquals(2, results.size());
        assertEquals(exactUuid.toString(), results.get(0).uuid());
        assertEquals("NAME123", results.get(0).username());
    }

    @Test
    void searchMarksOnlyActiveBanHoldersAsBannedWithoutLoadingPunishments() {
        Player banned = player(UUID.fromString("88888888-8888-8888-8888-888888888888"), List.of("modltarget"), NOW);
        Player online = player(UUID.fromString("99999999-9999-9999-9999-999999999999"), List.of("modltarget2"), NOW);
        online.data().setOnline(true);
        when(playerRepository.search("modltarget", 100)).thenReturn(List.of(online, banned));
        when(playerRepository.findEnforcedBanHolders(any(), eq(NOW))).thenReturn(Set.of(banned.getId()));

        List<PlayerSearchResult> results = playerService.searchPlayers(server, "modltarget");

        assertEquals(List.of("Banned", "Online"), results.stream().map(PlayerSearchResult::status).toList());
    }

    @Test
    void findBestByUsernameDelegatesTheRankedLookupWithTheRequestedParts() {
        Player player = player(UUID.randomUUID(), List.of("modltarget"), NOW);
        when(playerRepository.findByUsernameIgnoreCase("modltarget", PlayerParts.USERNAMES)).thenReturn(Optional.of(player));

        Player resolved = playerService.findBestByUsername(server, " modltarget ", PlayerParts.USERNAMES).orElseThrow();

        assertSame(player, resolved);
    }

    @Test
    void uuidSearchNormalizesCaseBeforeQuerying() {
        UUID playerUuid = UUID.fromString("77777777-7777-7777-7777-777777777777");
        String uppercaseUuid = playerUuid.toString().toUpperCase(Locale.ROOT);

        Player player = player(playerUuid, List.of("SomePlayer"), NOW);
        when(playerRepository.findByMinecraftUuid(playerUuid.toString(), PlayerParts.USERNAMES))
            .thenReturn(Optional.of(player));

        List<PlayerSearchResult> results = playerService.searchPlayers(server, uppercaseUuid);

        verify(playerRepository).findByMinecraftUuid(playerUuid.toString(), PlayerParts.USERNAMES);

        assertFalse(results.isEmpty());
        assertEquals(playerUuid.toString(), results.get(0).uuid());
    }

    @Test
    void undashedUuidSearchFindsThePlayerByItsCanonicalUuid() {
        UUID playerUuid = UUID.fromString("a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d");
        Player player = player(playerUuid, List.of("SomePlayer"), NOW);
        when(playerRepository.findByMinecraftUuid(playerUuid.toString(), PlayerParts.USERNAMES))
            .thenReturn(Optional.of(player));

        List<PlayerSearchResult> results = playerService.searchPlayers(server, "A1B2C3D4E5F64A7B8C9D0E1F2A3B4C5D");

        assertEquals(List.of(playerUuid.toString()), results.stream().map(PlayerSearchResult::uuid).toList());
    }

    @Test
    void canonicalUuidSearchFindsThePlayer() {
        UUID playerUuid = UUID.fromString("a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d");
        Player player = player(playerUuid, List.of("SomePlayer"), NOW);
        when(playerRepository.findByMinecraftUuid(playerUuid.toString(), PlayerParts.USERNAMES))
            .thenReturn(Optional.of(player));

        List<PlayerSearchResult> results = playerService.searchPlayers(server, " " + playerUuid + " ");

        assertEquals(List.of(playerUuid.toString()), results.stream().map(PlayerSearchResult::uuid).toList());
    }

    @Test
    void looseUuidTextIsLookedUpInCanonicalForm() {
        UUID playerUuid = UUID.fromString("1-2-3-4-5");
        Player player = player(playerUuid, List.of("SomePlayer"), NOW);
        when(playerRepository.findByMinecraftUuid("00000001-0002-0003-0004-000000000005", PlayerParts.USERNAMES))
            .thenReturn(Optional.of(player));

        List<PlayerSearchResult> results = playerService.searchPlayers(server, "1-2-3-4-5");

        assertEquals(List.of(playerUuid.toString()), results.stream().map(PlayerSearchResult::uuid).toList());
    }

    @Test
    void nonUuidSearchUsesTheUsernameSearch() {
        Player player = player(UUID.fromString("12121212-1212-1212-1212-121212121212"), List.of("Notch"), NOW);
        when(playerRepository.search("Notch", 100)).thenReturn(List.of(player));

        List<PlayerSearchResult> results = playerService.searchPlayers(server, "Notch");

        assertEquals(List.of("Notch"), results.stream().map(PlayerSearchResult::username).toList());
        verify(playerRepository, never()).findByMinecraftUuid(any(), any(PlayerParts[].class));
    }
}
