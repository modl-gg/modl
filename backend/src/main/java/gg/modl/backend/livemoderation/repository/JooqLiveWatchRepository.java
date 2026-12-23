package gg.modl.backend.livemoderation.repository;

import static gg.modl.backend.database.jooq.Tables.LIVE_WATCH;

import gg.modl.backend.database.ColumnLookups;
import gg.modl.backend.database.TextLimits;
import gg.modl.backend.database.UnitFrame;
import gg.modl.backend.database.Upserts;
import gg.modl.backend.database.jooq.tables.records.LiveWatchRecord;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqLiveWatchRepository implements LiveWatchRepository {
    private final DSLContext dsl;
    private final Upserts upserts;

    @Override
    public void put(LiveWatchRow watch) {
        UnitFrame.requireWrite();
        LiveWatchRecord row = new LiveWatchRecord();
        row.setPlayerId(TextLimits.require(LIVE_WATCH.PLAYER_ID, watch.playerId()));
        row.setMinecraftUuid(TextLimits.require(LIVE_WATCH.MINECRAFT_UUID, watch.minecraftUuid()));
        row.setReason(watch.reason());
        row.setAddedBy(TextLimits.require(LIVE_WATCH.ADDED_BY, watch.addedBy()));
        row.setAddedAt(watch.addedAt());
        row.setExpiresAt(watch.expiresAt());
        upserts.onPrimaryKey(LIVE_WATCH, row, Map.of(
            LIVE_WATCH.REASON, row.getReason(),
            LIVE_WATCH.ADDED_BY, row.getAddedBy(),
            LIVE_WATCH.ADDED_AT, row.getAddedAt(),
            LIVE_WATCH.EXPIRES_AT, row.getExpiresAt()));
    }

    @Override
    public boolean remove(String playerId) {
        UnitFrame.requireWrite();
        if (!TextLimits.canMatch(LIVE_WATCH.PLAYER_ID, playerId)) {
            return false;
        }
        return dsl.deleteFrom(LIVE_WATCH).where(ColumnLookups.matches(LIVE_WATCH.PLAYER_ID, playerId)).execute() == 1;
    }

    @Override
    public boolean exists(String playerId, Instant now) {
        if (!TextLimits.canMatch(LIVE_WATCH.PLAYER_ID, playerId)) {
            return false;
        }
        return dsl.fetchExists(LIVE_WATCH, ColumnLookups.matches(LIVE_WATCH.PLAYER_ID, playerId).and(LIVE_WATCH.EXPIRES_AT.gt(now)));
    }

    @Override
    public int countActive(Instant now) {
        return dsl.fetchCount(LIVE_WATCH, LIVE_WATCH.EXPIRES_AT.gt(now));
    }

    @Override
    public List<LiveWatchRow> findActive(Instant now, int limit) {
        return dsl.selectFrom(LIVE_WATCH)
            .where(LIVE_WATCH.EXPIRES_AT.gt(now))
            .orderBy(LIVE_WATCH.EXPIRES_AT, LIVE_WATCH.PLAYER_ID)
            .limit(limit)
            .fetch(row -> new LiveWatchRow(row.getPlayerId(), row.getMinecraftUuid(), row.getReason(), row.getAddedBy(),
                row.getAddedAt(), row.getExpiresAt()));
    }
}
