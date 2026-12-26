package gg.modl.minecraft.core.imports.support;

import gg.modl.minecraft.core.imports.source.PunishmentKind;
import gg.modl.minecraft.core.imports.source.SourcePlayer;
import gg.modl.minecraft.core.imports.source.SourcePunishment;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerHistoryTest {
    private static final String ADDRESS = "198.51.100.7";

    private final PlayerHistory history = new PlayerHistory();

    @Test
    void aNameThatCameBackIsTheCurrentOne() {
        history.seen("Alpha", null, 100);
        history.seen("Beta", null, 200);
        history.seen(" Alpha ", null, 300);

        assertEquals(List.of(new SourcePlayer.Username("Beta", 200, 200), new SourcePlayer.Username("Alpha", 100, 300)),
                history.toPlayer("player").getUsernames());
    }

    @Test
    void anAddressKeepsItsNewestLoginAndCountsEveryOne() {
        for (int login = 1; login <= 5_000; login++) history.seen(null, ADDRESS, login);

        assertEquals(List.of(new SourcePlayer.Address(ADDRESS, 1, 5_000, 5_000)), history.toPlayer("player").getAddresses());
    }

    @Test
    void theFirstOrLastLoginSeenAgainCountsOnce() {
        history.seen(null, ADDRESS, 300);
        history.seen(null, ADDRESS, 100);
        history.seen(null, ADDRESS, 300);
        history.seen(null, ADDRESS, 100);

        assertEquals(List.of(new SourcePlayer.Address(ADDRESS, 100, 300, 2)), history.toPlayer("player").getAddresses());
    }

    @Test
    void missingAndEmptyValuesAreNoHistory() {
        history.seen(null, " ", 1);
        history.seen("", null, 1);

        assertTrue(history.toPlayer("player").getUsernames().isEmpty());
        assertTrue(history.toPlayer("player").getAddresses().isEmpty());
    }

    @Test
    void thePunishmentsOfAnAddressGoToTheirOwnerOnce() {
        Map<String, PlayerHistory> histories = new LinkedHashMap<>();
        histories.put("alice", history);
        histories.put("bob", new PlayerHistory());
        history.punished(ban("own", 200));
        Map<String, List<SourcePunishment>> byOwner = new HashMap<>();
        byOwner.put("alice", List.of(ban("address", 100)));
        byOwner.put("carol", List.of(ban("later", 100)));

        Map<String, SourcePlayer> players = PlayerHistory.toPlayers(histories, byOwner);

        assertEquals(List.of(ban("address", 100), ban("own", 200)), players.get("alice").getPunishments());
        assertTrue(players.get("bob").getPunishments().isEmpty());
        assertEquals(Map.of("carol", List.of(ban("later", 100))), byOwner);
    }

    private static SourcePunishment ban(String id, long at) {
        return SourcePunishment.builder().id(id).kind(PunishmentKind.BAN).issuedAt(at).build();
    }
}
