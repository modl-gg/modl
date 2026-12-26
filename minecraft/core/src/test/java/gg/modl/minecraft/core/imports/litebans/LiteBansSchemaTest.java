package gg.modl.minecraft.core.imports.litebans;

import gg.modl.minecraft.core.imports.source.PunishmentKind;
import gg.modl.minecraft.core.imports.source.Removal;
import gg.modl.minecraft.core.imports.source.SourceInventory;
import gg.modl.minecraft.core.imports.source.SourcePlayer;
import gg.modl.minecraft.core.imports.source.SourcePunishment;
import gg.modl.minecraft.core.imports.source.SourceReader;
import gg.modl.minecraft.core.imports.sql.SourceFixtures;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

import static gg.modl.minecraft.core.imports.sql.SourceFixtures.ALICE;
import static gg.modl.minecraft.core.imports.sql.SourceFixtures.BOB;
import static gg.modl.minecraft.core.imports.sql.SourceFixtures.DAY;
import static gg.modl.minecraft.core.imports.sql.SourceFixtures.HOUR;
import static gg.modl.minecraft.core.imports.sql.SourceFixtures.MOD;
import static gg.modl.minecraft.core.imports.sql.SourceFixtures.NOW;
import static gg.modl.minecraft.core.imports.sql.SourceFixtures.punishment;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class LiteBansSchemaTest {
    private static final String SCHEMA = "/gg/modl/minecraft/core/imports/litebans/schema.sql";
    private static final String JOIN = "INSERT INTO litebans_history (uuid, name, ip, date) VALUES (?, ?, ?, ?)";
    private static final String TABLE_TOKEN = "\\{(\\w+)}";
    private static final String TABLE_NAME = "litebans_$1";
    private static final String CONSOLE_UUID = "CONSOLE";
    private static final String ADMIN_UUID = "44444444-4444-4444-8444-444444444444";

    private final Map<String, Integer> fetchSizes = new HashMap<>();
    private Connection connection;

    @BeforeEach
    void createDatabase() throws Exception {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        SourceFixtures.runScript(connection, SCHEMA);
        joined(ALICE, "Alice", NOW - 3 * DAY);
        joined(BOB, "Bob", NOW - 2 * DAY);
        punished("bans", 1, ALICE, "Cheating", CONSOLE_UUID, null, NOW - DAY, -1);
        punished("mutes", 2, BOB, "Spam", MOD, "Mod", NOW - 2 * HOUR, 0);
        removed("mutes", 2, ADMIN_UUID, "Admin", "Appeal accepted", NOW - HOUR);
        punished("warnings", 3, BOB, "Language", MOD, "Mod", NOW - DAY, -1);
        punished("kicks", 4, ALICE, "AFK", CONSOLE_UUID, "Console", NOW - DAY, 0);
    }

    @AfterEach
    void closeDatabase() throws SQLException {
        connection.close();
    }

    @Test
    void everyQueryOfTheReaderRunsOnTheLiteBansSchema() throws Exception {
        try (SourceReader reader = open()) {
            SourceInventory inventory = reader.inventory();
            Map<String, SourcePlayer> players = SourceFixtures.players(reader);

            assertEquals(2, inventory.getPlayers());
            assertEquals(1, inventory.getBans());
            assertEquals(1, inventory.getMutes());
            assertEquals(1, inventory.getWarnings());
            assertEquals(1, inventory.getKicks());
            assertEquals(2, players.get(ALICE).getPunishments().size());
            assertEquals(2, players.get(BOB).getPunishments().size());
        }
    }

    @Test
    void theIssuerUuidMarksAConsoleIssuerWithoutAName() throws Exception {
        try (SourceReader reader = open()) {
            SourcePunishment ban = punishment(SourceFixtures.players(reader).get(ALICE), "litebans-ban-1");

            assertEquals(PunishmentKind.BAN, ban.getKind());
            assertEquals("Console", ban.getIssuerName());
            assertNull(ban.getRemoval());
        }
    }

    @Test
    void aRemovalKeepsTheRemoverTheDateAndTheReason() throws Exception {
        try (SourceReader reader = open()) {
            SourcePunishment mute = punishment(SourceFixtures.players(reader).get(BOB), "litebans-mute-2");
            Removal removal = mute.getRemoval();

            assertNotNull(removal);
            assertEquals("Mod", mute.getIssuerName());
            assertEquals("Admin", removal.getBy());
            assertEquals(NOW - HOUR, removal.getAt());
            assertEquals("Appeal accepted", removal.getReason());
        }
    }

    @Test
    void aWholeTableIsFetchedInPartsRatherThanAtOnce() throws Exception {
        try (SourceReader reader = open()) {
            reader.inventory();

            for (LiteBansTable table : LiteBansTable.values()) {
                assertEquals(500, fetchSizes.get(LiteBansReader.summaryOf(table)), table.name());
            }
            assertEquals(500, fetchSizes.get(LiteBansReader.HISTORY_PLAYERS));
        }
    }

    private SourceReader open() throws Exception {
        return new LiteBansSource(() -> true, () -> new SchemaDatabase(connection, fetchSizes), () -> NOW).open();
    }

    private void joined(String uuid, String name, long at) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(JOIN)) {
            statement.setString(1, uuid);
            statement.setString(2, name);
            statement.setString(3, "198.51.100.7");
            statement.setLong(4, at);
            statement.executeUpdate();
        }
    }

    private void punished(String table, int id, String uuid, String reason, String issuerUuid, @Nullable String issuerName,
                          long time, long until) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(String.format(
                "INSERT INTO litebans_%s (id, uuid, reason, banned_by_uuid, banned_by_name, time, until, active) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", table))) {
            statement.setInt(1, id);
            statement.setString(2, uuid);
            statement.setString(3, reason);
            statement.setString(4, issuerUuid);
            statement.setString(5, issuerName);
            statement.setLong(6, time);
            statement.setLong(7, until);
            statement.setBoolean(8, true);
            statement.executeUpdate();
        }
    }

    private void removed(String table, int id, String removerUuid, String removerName, String reason, long at)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(String.format(
                "UPDATE litebans_%s SET active = 0, removed_by_uuid = ?, removed_by_name = ?, "
                        + "removed_by_reason = ?, removed_by_date = ? WHERE id = ?", table))) {
            statement.setString(1, removerUuid);
            statement.setString(2, removerName);
            statement.setString(3, reason);
            statement.setLong(4, at);
            statement.setInt(5, id);
            statement.executeUpdate();
        }
    }

    private static final class SchemaDatabase implements LiteBansStatements {
        private final Connection connection;
        private final Map<String, Integer> fetchSizes;

        private SchemaDatabase(Connection connection, Map<String, Integer> fetchSizes) {
            this.connection = connection;
            this.fetchSizes = fetchSizes;
        }

        @Override
        public PreparedStatement prepareStatement(String query) throws SQLException {
            PreparedStatement statement = connection.prepareStatement(query.replaceAll(TABLE_TOKEN, TABLE_NAME));
            return (PreparedStatement) Proxy.newProxyInstance(SchemaDatabase.class.getClassLoader(),
                    new Class<?>[]{PreparedStatement.class}, (proxy, method, arguments) -> {
                        if ("setFetchSize".equals(method.getName())) fetchSizes.put(query, (Integer) arguments[0]);
                        return method.invoke(statement, arguments);
                    });
        }

        @Override
        public void close() {
        }
    }
}
