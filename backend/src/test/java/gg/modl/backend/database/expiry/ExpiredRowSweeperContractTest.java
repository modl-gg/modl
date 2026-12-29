package gg.modl.backend.database.expiry;

import static gg.modl.backend.database.jooq.Tables.MINECRAFT_LINK_CODES;
import static gg.modl.backend.database.jooq.Tables.PLAYER_NOTIFICATIONS;
import static org.junit.jupiter.api.Assertions.assertEquals;

import gg.modl.backend.database.KernelRows;
import gg.modl.backend.database.jooq.tables.records.MinecraftLinkCodesRecord;
import gg.modl.backend.database.jooq.tables.records.PlayerNotificationsRecord;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import org.junit.jupiter.api.io.TempDir;

class ExpiredRowSweeperContractTest {
    private static final int EXPIRED_PER_TABLE = 1_100;
    private static final int UNEXPIRED_PER_TABLE = 6;
    private static final List<String> PLAYERS = List.of("p1", "p2", "p3");
    private static final Instant NOW = KernelRows.NOW;
    private static final Duration LIFETIME = Duration.ofDays(1);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void expiredRowsAreDeletedInUnitsOfFiveHundredAndUnexpiredRowsStay(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            seedCodes(database);
            seedNotifications(database);
            BatchRecordingUnits units = new BatchRecordingUnits(database.unitOfWork());
            ExpiredRowSweeper sweeper = new ExpiredRowSweeper(List.of(
                new ExpiringRows(MINECRAFT_LINK_CODES, MINECRAFT_LINK_CODES.EXPIRES_AT),
                ExpiringRows.keptFor(PLAYER_NOTIFICATIONS, PLAYER_NOTIFICATIONS.CREATED_AT, () -> LIFETIME)),
                units, database.dsl(), database.clock());

            long deleted = sweeper.sweep();

            assertEquals(2L * EXPIRED_PER_TABLE, deleted);
            assertEquals(List.<Object>of(500, 500, 100, 500, 500, 100), units.results());
            assertUnexpiredCodesRemain(database);
            assertEquals(UNEXPIRED_PER_TABLE, database.dsl().fetchCount(PLAYER_NOTIFICATIONS));
            assertEquals(0, database.dsl().fetchCount(PLAYER_NOTIFICATIONS,
                PLAYER_NOTIFICATIONS.CREATED_AT.lt(NOW.minus(LIFETIME))));
        }
    }

    @SqlContractTest
    void theConfiguredSweeperDeletesEveryExpiredRowAcrossItsTables(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            seedCodes(database);

            long deleted = database.bean(ExpiredRowSweeper.class).sweep();

            assertEquals(EXPIRED_PER_TABLE, deleted);
            assertUnexpiredCodesRemain(database);
        }
    }

    private static void assertUnexpiredCodesRemain(SqlTestDatabase database) {
        assertEquals(UNEXPIRED_PER_TABLE, database.dsl().fetchCount(MINECRAFT_LINK_CODES));
        assertEquals(0, database.dsl().fetchCount(MINECRAFT_LINK_CODES, MINECRAFT_LINK_CODES.EXPIRES_AT.lt(NOW)));
    }

    private static void seedCodes(SqlTestDatabase database) {
        List<MinecraftLinkCodesRecord> codes = new ArrayList<>();
        for (int row = 0; row < EXPIRED_PER_TABLE + UNEXPIRED_PER_TABLE; row++) {
            codes.add(new MinecraftLinkCodesRecord("code-" + row, "hash-" + row, "user" + row + "@example.com", expiry(row), NOW));
        }
        database.unitOfWork().write(() -> database.dsl().batchInsert(codes).execute());
    }

    private static void seedNotifications(SqlTestDatabase database) {
        PLAYERS.forEach(player -> KernelRows.insert(database, KernelRows.player(player)));
        List<PlayerNotificationsRecord> notifications = new ArrayList<>();
        for (int row = 0; row < EXPIRED_PER_TABLE + UNEXPIRED_PER_TABLE; row++) {
            notifications.add(new PlayerNotificationsRecord(PLAYERS.get(row % PLAYERS.size()), "notification-" + row,
                expiry(row).minus(LIFETIME), "NOTICE", "Notice", null));
        }
        database.unitOfWork().write(() -> database.dsl().batchInsert(notifications).execute());
    }

    private static Instant expiry(int row) {
        if (row >= EXPIRED_PER_TABLE) {
            return NOW.plus(Duration.ofMinutes(row - EXPIRED_PER_TABLE));
        }
        return NOW.minus(Duration.ofSeconds(row + 1L));
    }

    private static final class BatchRecordingUnits implements UnitOfWork {
        private final UnitOfWork delegate;
        private final List<Object> results = new CopyOnWriteArrayList<>();

        private BatchRecordingUnits(UnitOfWork delegate) {
            this.delegate = delegate;
        }

        List<Object> results() {
            return List.copyOf(results);
        }

        @Override
        public <T> T write(Supplier<T> unit) {
            T result = delegate.write(unit);
            results.add(result);
            return result;
        }

        @Override
        public void write(Runnable unit) {
            delegate.write(unit);
        }

        @Override
        public <T> T read(Supplier<T> unit) {
            return delegate.read(unit);
        }

        @Override
        public <T> T report(Supplier<T> unit) {
            return delegate.report(unit);
        }

        @Override
        public void afterCommit(Runnable effect) {
            delegate.afterCommit(effect);
        }
    }
}
