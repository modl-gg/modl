package gg.modl.minecraft.core.imports.sql;

import gg.modl.minecraft.core.imports.source.SourceException;
import gg.modl.minecraft.core.imports.source.SourcePlayer;
import gg.modl.minecraft.core.imports.source.UnreadablePlayerException;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BatchedPlayersTest {
    private static final List<String> EIGHT = List.of("a", "b", "c", "d", "e", "f", "g", "h");

    private final List<List<String>> loads = new ArrayList<>();

    @Test
    void anUnreadablePlayerIsFoundByHalvesAndFailsAloneInItsPlace() throws Exception {
        BatchedPlayers players = new BatchedPlayers(BatchedPlayers.Keys.of(EIGHT), keys -> loadWithout("f", keys), () -> { }, 8);

        assertEquals(List.of("a", "b", "c", "d", "e", "!f", "g", "h"), readAll(players));
        assertEquals(List.of(EIGHT, List.of("a", "b", "c", "d"), List.of("e", "f", "g", "h"), List.of("e", "f"),
                List.of("e"), List.of("f"), List.of("g", "h")), loads);
    }

    @Test
    void theBatchSizeIsTheSizeOfAPage() throws Exception {
        BatchedPlayers players = new BatchedPlayers(BatchedPlayers.Keys.of(EIGHT), keys -> loadWithout("none", keys), () -> { }, 3);

        assertEquals(EIGHT, readAll(players));
        assertEquals(List.of(List.of("a", "b", "c"), List.of("d", "e", "f"), List.of("g", "h")), loads);
    }

    @Test
    void aLostDatabaseEndsTheReadInsteadOfFailingEveryPlayer() {
        BatchedPlayers players = new BatchedPlayers(BatchedPlayers.Keys.of(EIGHT), keys -> loadWithout("a", keys), () -> {
            throw new SQLException("Connection reset");
        }, 8);

        assertThrows(SourceException.class, players::next);
        assertEquals(1, loads.size());
    }

    private Map<String, SourcePlayer> loadWithout(String unreadable, List<String> keys) throws SQLException {
        loads.add(new ArrayList<>(keys));
        if (keys.contains(unreadable)) throw new SQLException("Bad row");
        Map<String, SourcePlayer> loaded = new HashMap<>();
        for (String key : keys) loaded.put(key, new SourcePlayer(key, List.of(), List.of(), List.of()));
        return loaded;
    }

    private static List<String> readAll(BatchedPlayers players) throws SourceException {
        List<String> read = new ArrayList<>();
        while (true) {
            try {
                SourcePlayer player = players.next();
                if (player == null) return read;
                read.add(player.getUuid());
            } catch (UnreadablePlayerException unreadable) {
                read.add("!" + unreadable.getPlayer());
            }
        }
    }
}
