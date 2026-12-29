package gg.modl.backend.livemoderation.repository;

import static gg.modl.backend.database.jooq.Tables.LIVE_WATCH;
import static gg.modl.backend.database.jooq.Tables.LIVE_WATCH_ADDS;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.Upserts;
import gg.modl.backend.database.jooq.tables.records.LiveWatchRecord;
import gg.modl.backend.database.text.ColumnLookups;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.unit.UnitFrame;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
        row.setReason(TextLimits.require(LIVE_WATCH.REASON, watch.reason()));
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
    public Optional<LiveWatchRow> find(String playerId) {
        if (!TextLimits.canMatch(LIVE_WATCH.PLAYER_ID, playerId)) {
            return Optional.empty();
        }
        return dsl.selectFrom(LIVE_WATCH)
            .where(ColumnLookups.matches(LIVE_WATCH.PLAYER_ID, playerId))
            .fetchOptional(JooqLiveWatchRepository::toRow);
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
            .fetch(JooqLiveWatchRepository::toRow);
    }

    @Override
    public int countAddsSince(String staffKey, Instant since) {
        if (!TextLimits.canMatch(LIVE_WATCH_ADDS.STAFF_KEY, staffKey)) {
            return 0;
        }
        return dsl.fetchCount(LIVE_WATCH_ADDS, ColumnLookups.matches(LIVE_WATCH_ADDS.STAFF_KEY, staffKey)
            .and(LIVE_WATCH_ADDS.ADDED_AT.ge(since)));
    }

    @Override
    public void recordAdd(String staffKey, Instant at, Instant expiresAt) {
        UnitFrame.requireWrite();
        dsl.insertInto(LIVE_WATCH_ADDS)
            .set(LIVE_WATCH_ADDS.ID, TextLimits.require(LIVE_WATCH_ADDS.ID, EntityIds.next()))
            .set(LIVE_WATCH_ADDS.STAFF_KEY, TextLimits.require(LIVE_WATCH_ADDS.STAFF_KEY, staffKey))
            .set(LIVE_WATCH_ADDS.ADDED_AT, at)
            .set(LIVE_WATCH_ADDS.EXPIRES_AT, expiresAt)
            .execute();
    }

    private static LiveWatchRow toRow(LiveWatchRecord row) {
        return new LiveWatchRow(row.getPlayerId(), row.getMinecraftUuid(), row.getReason(), row.getAddedBy(), row.getAddedAt(),
            row.getExpiresAt());
    }
}
