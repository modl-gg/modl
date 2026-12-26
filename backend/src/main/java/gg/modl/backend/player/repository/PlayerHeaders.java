package gg.modl.backend.player.repository;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.jooq.tables.records.PlayersRecord;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jooq.DSLContext;

final class PlayerHeaders {
    private final DSLContext dsl;

    PlayerHeaders(DSLContext dsl) {
        this.dsl = dsl;
    }

    Optional<PlayersRecord> byUuid(String uuid) {
        return dsl.selectFrom(PLAYERS).where(PLAYERS.MINECRAFT_UUID.eq(PlayerColumns.uuid(uuid))).fetchOptional();
    }

    Map<String, String> idsByUuid(Collection<String> uuids) {
        Map<String, String> ids = new HashMap<>();
        for (List<String> chunk : InClauseChunks.<String>of(uuids)) {
            dsl.select(PLAYERS.MINECRAFT_UUID, PLAYERS.ID)
                .from(PLAYERS)
                .where(PLAYERS.MINECRAFT_UUID.in(chunk))
                .fetch()
                .forEach(row -> ids.put(row.value1(), row.value2()));
        }
        return ids;
    }
}
