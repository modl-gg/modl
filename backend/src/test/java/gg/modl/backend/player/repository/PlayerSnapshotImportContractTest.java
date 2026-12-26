package gg.modl.backend.player.repository;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static gg.modl.backend.database.jooq.Tables.PLAYER_IPS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;
import static gg.modl.backend.player.repository.PlayerFixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.IPEntry;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class PlayerSnapshotImportContractTest {
    private static final UUID FIRST = UUID.fromString("0b7e8a3c-6c55-4b3a-9d8a-111111111111");
    private static final UUID SECOND = UUID.fromString("0b7e8a3c-6c55-4b3a-9d8a-222222222222");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aSnapshotKeepsItsIdsAndCreationTime(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerImportRepository imports = PlayerRepositories.on(database).imports();
            SnapshotImportResult result = imports.importSnapshots(
                List.of(new PlayerSnapshot(player("archived-id", "kept-punishment"), NOW.minus(Duration.ofDays(400)))), id -> "x-" + id,
                ImportedAddressRetention.STANDARD);

            assertThat(result.storedIdByUuid()).containsEntry(FIRST.toString(), "archived-id");
            assertThat(result.punishments()).containsExactly(new ImportedPunishment(FIRST.toString(), "kept-punishment"));
            assertThat(database.dsl().fetchSingle(PLAYERS).getCreatedAt()).isEqualTo(NOW.minus(Duration.ofDays(400)));
            assertThat(database.dsl().fetchSingle(PUNISHMENTS).getId()).isEqualTo("kept-punishment");
        }
    }

    @SqlContractTest
    void aLivePlayerKeepsItsIdAndAClashingPunishmentIdIsRenamed(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerImportRepository imports = PlayerRepositories.on(database).imports();
            imports.importSnapshots(List.of(new PlayerSnapshot(player("live-id", "taken"), NOW)), id -> "x-" + id, ImportedAddressRetention.STANDARD);

            SnapshotImportResult again = imports.importSnapshots(
                List.of(new PlayerSnapshot(player("archived-id", "taken"), NOW.minus(Duration.ofDays(1)))), id -> "renamed-" + id,
                ImportedAddressRetention.STANDARD);

            assertThat(again.storedIdByUuid()).containsEntry(FIRST.toString(), "live-id");
            assertThat(again.merged()).isEqualTo(1);
            assertThat(again.renamedPunishmentIds()).containsEntry("taken", "renamed-taken");
            assertThat(again.punishments()).containsExactly(new ImportedPunishment(FIRST.toString(), "renamed-taken"));
            assertThat(database.dsl().fetchCount(PUNISHMENTS)).isEqualTo(2);
            assertThat(database.dsl().fetchSingle(PLAYERS).getCreatedAt()).isEqualTo(NOW.minus(Duration.ofDays(1)));
        }
    }

    @SqlContractTest
    void aHostedImportRetainsTheAddressesItWritesOnlyWhenHistoryIsKept(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerImportRepository imports = PlayerRepositories.on(database).imports();
            Player kept = player("kept-id", "p-1");
            kept.getIpAddresses().add(IPEntry.builder().ipAddress("203.0.113.9").firstLogin(NOW.minus(Duration.ofDays(500)))
                .lastLogin(NOW.minus(Duration.ofDays(500))).loginCount(1L).build());

            imports.importSnapshots(List.of(new PlayerSnapshot(kept, NOW)), id -> "x-" + id, ImportedAddressRetention.KEPT);

            assertThat(database.dsl().fetchSingle(PLAYER_IPS).getRetainedUntilAt())
                .isEqualTo(ImportedAddressRetention.KEPT.retainedUntil());
        }
    }

    @SqlContractTest
    void oneCallMergesAKnownPlayerAndAddsANewOne(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepositories repositories = PlayerRepositories.on(database);
            Times recent = new Times(NOW.minus(Duration.ofDays(2)), NOW.minus(Duration.ofHours(2)), NOW.minus(Duration.ofHours(1)), 60);
            Times archived = new Times(NOW.minus(Duration.ofDays(400)), NOW.minus(Duration.ofDays(30)), NOW.minus(Duration.ofDays(29)), 7200);
            PlayerFixtures.seed(repositories, player("live-id", FIRST, "Steve", recent, "live-ban", "live-note"));
            Instant archivedAt = NOW.minus(Duration.ofDays(500));
            List<PlayerSnapshot> snapshots = List.of(
                new PlayerSnapshot(player("archived-first", FIRST, "OldSteve", archived, "first-ban", "first-note"), archivedAt),
                new PlayerSnapshot(player("archived-second", SECOND, "Alex", archived, "second-ban", "second-note"), archivedAt));

            SnapshotImportResult result = repositories.imports().importSnapshots(snapshots, id -> "again-" + id,
                ImportedAddressRetention.STANDARD);

            assertThat(result.created()).isEqualTo(1);
            assertThat(result.merged()).isEqualTo(1);
            assertThat(result.storedIdByUuid()).containsEntry(FIRST.toString(), "live-id").containsEntry(SECOND.toString(), "archived-second");
            Times widened = new Times(archived.firstJoin(), recent.lastLogin(), recent.lastLogout(), archived.playtimeSeconds());
            assertStored(repositories, FIRST, "Steve", widened, Set.of("OldSteve", "Steve"), Set.of("live-note", "first-note"));
            assertStored(repositories, SECOND, "Alex", archived, Set.of("Alex"), Set.of("second-note"));
            assertThat(punishmentIds(repositories, FIRST)).containsExactlyInAnyOrder("live-ban", "first-ban");
            assertThat(punishmentIds(repositories, SECOND)).containsExactly("second-ban");
            assertThat(createdAt(database)).containsOnly(archivedAt);

            SnapshotImportResult again = repositories.imports().importSnapshots(snapshots, id -> "again-" + id,
                ImportedAddressRetention.STANDARD);

            assertThat(again.created()).isZero();
            assertThat(again.merged()).isEqualTo(2);
            assertStored(repositories, FIRST, "Steve", widened, Set.of("OldSteve", "Steve"), Set.of("live-note", "first-note"));
            assertStored(repositories, SECOND, "Alex", archived, Set.of("Alex"), Set.of("second-note"));
            assertThat(createdAt(database)).containsOnly(archivedAt);
        }
    }

    private static void assertStored(PlayerRepositories repositories, UUID uuid, String currentName, Times times, Set<String> names,
                                     Set<String> noteIds) {
        Player stored = stored(repositories, uuid);
        assertThat(stored.data().firstJoin()).isEqualTo(times.firstJoin());
        assertThat(stored.data().lastLogin()).isEqualTo(times.lastLogin());
        assertThat(stored.data().lastLogout()).isEqualTo(times.lastLogout());
        assertThat(stored.data().totalPlaytimeSeconds().longValue()).isEqualTo(times.playtimeSeconds());
        assertThat(repositories.players().findByMinecraftUuid(uuid.toString()).orElseThrow().getUsernames())
            .extracting(UsernameEntry::username).containsExactly(currentName);
        assertThat(stored.getUsernames()).extracting(UsernameEntry::username).containsExactlyInAnyOrderElementsOf(names);
        assertThat(stored.getNotes()).extracting(NoteEntry::getId).containsExactlyInAnyOrderElementsOf(noteIds);
    }

    private static List<String> punishmentIds(PlayerRepositories repositories, UUID uuid) {
        return stored(repositories, uuid).getPunishments().stream().map(Punishment::getId).toList();
    }

    private static Player stored(PlayerRepositories repositories, UUID uuid) {
        return repositories.players().findByMinecraftUuid(uuid.toString(), PlayerParts.values()).orElseThrow();
    }

    private static List<Instant> createdAt(SqlTestDatabase database) {
        return database.dsl().select(PLAYERS.CREATED_AT).from(PLAYERS).fetch(PLAYERS.CREATED_AT);
    }

    private static Player player(String id, String punishmentId) {
        return player(id, FIRST, "Steve", new Times(null, null, null, 0), punishmentId, null);
    }

    private static Player player(String id, UUID uuid, String name, Times times, String punishmentId, @Nullable String noteId) {
        Map<String, Object> data = new HashMap<>();
        data.put("enforcementCategory", ResolvedCategory.BAN.name());
        Punishment punishment = new Punishment(punishmentId, 2, "Moderator", null, PunishmentIssuerKind.STAFF, NOW, NOW, new ArrayList<>(), new ArrayList<>(),
            new ArrayList<>(), new ArrayList<>(), data);
        Player player = Player.builder()
            .id(id)
            .minecraftUuid(uuid)
            .usernames(new ArrayList<>(List.of(new UsernameEntry(name, times.firstJoin() == null ? NOW : times.firstJoin()))))
            .ipAddresses(new ArrayList<>())
            .punishments(new ArrayList<>(List.of(punishment)))
            .build();
        if (noteId != null) {
            player.getNotes().add(new NoteEntry(noteId, "watch", NOW, "Moderator", null, PlayerNoteKind.NOTE));
        }
        player.data().setFirstJoin(times.firstJoin());
        player.data().setLastLogin(times.lastLogin());
        player.data().setLastLogout(times.lastLogout());
        player.data().setTotalPlaytimeSeconds(times.playtimeSeconds());
        return player;
    }

    private record Times(@Nullable Instant firstJoin, @Nullable Instant lastLogin, @Nullable Instant lastLogout, long playtimeSeconds) {
    }
}
