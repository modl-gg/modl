package gg.modl.backend.replay.service;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENT_MODIFICATIONS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENT_TICKETS;
import static gg.modl.backend.database.jooq.Tables.REPLAYS;
import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static gg.modl.backend.database.jooq.Tables.TICKET_MEDIA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.backup.RestoredDatabaseMarker;
import gg.modl.backend.database.jooq.tables.records.PlayersRecord;
import gg.modl.backend.database.jooq.tables.records.PunishmentModificationsRecord;
import gg.modl.backend.database.jooq.tables.records.PunishmentTicketsRecord;
import gg.modl.backend.database.jooq.tables.records.PunishmentsRecord;
import gg.modl.backend.database.jooq.tables.records.ReplaysRecord;
import gg.modl.backend.database.jooq.tables.records.TicketMediaRecord;
import gg.modl.backend.database.jooq.tables.records.TicketsRecord;
import gg.modl.backend.database.unit.UnitFrame;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.media.hold.ActivePunishmentMediaHold;
import gg.modl.backend.media.hold.MediaHold;
import gg.modl.backend.media.hold.OpenShareMediaHold;
import gg.modl.backend.media.hold.OpenTicketMediaHold;
import gg.modl.backend.media.retention.MediaRetentionSweep;
import gg.modl.backend.media.share.JooqMediaShareRepository;
import gg.modl.backend.media.share.MediaShare;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentState;
import gg.modl.backend.punishment.repository.JooqPunishmentRepository;
import gg.modl.backend.replay.repository.JooqReplayRepository;
import gg.modl.backend.replay.settings.ReplayRetentionSettings;
import gg.modl.backend.replay.settings.ReplayRetentionSettingsService;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.media.JooqTicketMediaRepository;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;

class ReplayRetentionContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final Instant EXPIRED = NOW.minus(Duration.ofDays(20));
    private static final long ONE_DAY = Duration.ofDays(1).toMillis();

    private final Server server = TestServers.server("server", "admin@example.com");
    private final List<String> deletedObjects = new ArrayList<>();

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void unresolvedTicketsAndActiveOrUnstartedPunishmentsHoldTheirReplays(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Seed seed = new Seed(database);
            seed.replayWithTicket("open", "open");
            seed.replayWithTicket("unfinished", "unfinished");
            seed.replayWithTicket("closed", "closed");
            seed.replayWithPunishment("permanent", null, NOW.minusSeconds(60), null, PunishmentState.MAX);
            seed.replayWithPunishment("running", null, NOW.minusSeconds(60), ONE_DAY, NOW.plusSeconds(60));
            seed.replayWithPunishment("ends-now", null, NOW.minusSeconds(60), 60_000L, NOW);
            seed.replayWithPunishment("not-started", null, null, ONE_DAY, PunishmentState.MAX);
            seed.replayWithPunishment("expired", null, EXPIRED, ONE_DAY, NOW.minusMillis(1));
            seed.replayWithPunishment("unstarted", "Unstarted", null, ONE_DAY, PunishmentState.INACTIVE);
            List<String> pardoned = new ArrayList<>();
            for (PunishmentModificationType type : PunishmentModificationType.values()) {
                String id = "unstarted-" + type.name();
                seed.replayWithPunishment(id, "Unstarted", null, ONE_DAY, PunishmentState.INACTIVE);
                seed.modification(id, type);
                if (type.endsEnforcement()) {
                    pardoned.add(id);
                }
            }
            seed.replay("unreferenced", EXPIRED);
            seed.replay("recent", NOW.minus(Duration.ofDays(9)));

            long purged = task(database).purge(server, NOW);

            List<String> removed = new ArrayList<>(pardoned);
            removed.addAll(List.of("closed", "expired", "unreferenced"));
            assertThat(purged).isEqualTo(removed.size());
            List<String> kept = new ArrayList<>(List.of(
                "open", "unfinished", "permanent", "running", "ends-now", "not-started", "unstarted", "recent"));
            for (PunishmentModificationType type : PunishmentModificationType.values()) {
                if (!type.endsEnforcement()) {
                    kept.add("unstarted-" + type.name());
                }
            }
            assertThat(storedReplayIds(database)).containsExactlyInAnyOrderElementsOf(kept);
            assertThat(deletedObjects).containsExactlyInAnyOrderElementsOf(removed.stream().map(Seed::keyOf).toList());
        }
    }

    @SqlContractTest
    void aTimedPunishmentHoldsItsReplayUntilItHasRunFromItsLateStart(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Seed seed = new Seed(database);
            seed.replayWithPunishment("offline", null, null, ONE_DAY, PunishmentState.MAX);
            database.clock().advance(Duration.ofDays(2));
            Instant startedAt = database.clock().instant();

            assertThat(task(database).purge(server, startedAt)).isZero();

            database.unitOfWork().write(() -> database.dsl().update(PUNISHMENTS)
                .set(PUNISHMENTS.STARTED_AT, startedAt)
                .set(PUNISHMENTS.ACTIVE_UNTIL_AT, startedAt.plusMillis(ONE_DAY))
                .where(PUNISHMENTS.ID.eq("offline"))
                .execute());
            database.clock().advance(Duration.ofDays(1));
            assertThat(task(database).purge(server, database.clock().instant())).isZero();

            database.clock().advance(Duration.ofMillis(1));
            assertThat(task(database).purge(server, database.clock().instant())).isEqualTo(1);
            assertThat(storedReplayIds(database)).isEmpty();
        }
    }

    @SqlContractTest
    void pagesOfHeldReplaysDoNotStarveTheOnesBehindThem(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Seed seed = new Seed(database);
            int held = MediaRetentionSweep.PAGE_SIZE * 3;
            database.unitOfWork().write(() -> IntStream.range(0, held)
                .forEach(index -> seed.replayWithTicket("held-" + index, "open")));
            seed.replay("free", EXPIRED.plusSeconds(1));

            assertThat(task(database).purge(server, NOW)).isEqualTo(1);

            assertThat(storedReplayIds(database)).hasSize(held).doesNotContain("free");
            assertThat(deletedObjects).containsExactly(Seed.keyOf("free"));
        }
    }

    @SqlContractTest
    void aReplayWithoutAStoredObjectIsPurgedAndUnlinkedFromItsTicket(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Seed seed = new Seed(database);
            seed.replayWithTicket("keyless", "closed");
            database.unitOfWork().write(() -> database.dsl().update(REPLAYS).setNull(REPLAYS.STORAGE_KEY).execute());

            assertThat(task(database).purge(server, NOW)).isEqualTo(1);

            assertThat(storedReplayIds(database)).isEmpty();
            assertThat(database.dsl().fetchCount(TICKET_MEDIA)).isZero();
            assertThat(deletedObjects).isEmpty();
        }
    }

    @SqlContractTest
    void aLinkThatNeverExpiresHoldsItsReplayUntilItIsRevoked(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Seed seed = new Seed(database);
            seed.replay("shared", EXPIRED);
            seed.replay("lapsed-link", EXPIRED);
            JooqMediaShareRepository shares = new JooqMediaShareRepository(database.dsl());
            database.unitOfWork().write(() -> {
                shares.insertWithinLimit(new MediaShare("s1", MediaKind.REPLAY, "shared", "a".repeat(64), "Moderator", EXPIRED, null, null, 0L,
                    null),
                    25, 25, EXPIRED);
                shares.insertWithinLimit(new MediaShare("s2", MediaKind.REPLAY, "lapsed-link", "b".repeat(64), "Moderator",
                    EXPIRED, NOW.minusSeconds(1), null, 0L, null), 25, 25, EXPIRED);
            });

            assertThat(task(database).purge(server, NOW)).isEqualTo(1);
            assertThat(storedReplayIds(database)).containsExactly("shared");

            database.unitOfWork().write(() -> shares.revoke("s1", NOW));
            assertThat(task(database).purge(server, NOW)).isEqualTo(1);
            assertThat(storedReplayIds(database)).isEmpty();
            assertThat(deletedObjects).containsExactlyInAnyOrder(Seed.keyOf("lapsed-link"), Seed.keyOf("shared"));
        }
    }

    @SqlContractTest
    void theSharedFileOfAReplayGoesWithTheReplay(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Seed seed = new Seed(database);
            seed.replay("shared", EXPIRED);
            database.unitOfWork().write(() -> database.dsl().update(REPLAYS)
                .set(REPLAYS.SHARE_STORAGE_KEY, "modl/replays/public.modlreplay").execute());

            assertThat(task(database).purge(server, NOW)).isEqualTo(1);

            assertThat(deletedObjects).containsExactlyInAnyOrder(Seed.keyOf("shared"), "modl/replays/public.modlreplay");
        }
    }

    @SqlContractTest
    void replaysOfARestoredDatabaseAreProtected(DialectTarget target) throws IOException {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Seed seed = new Seed(database);
            Instant restoredAt = NOW.minus(Duration.ofDays(12));
            seed.replay("before-the-restore", EXPIRED);
            seed.replay("after-the-restore", restoredAt);
            new RestoredDatabaseMarker(dataDirectory).begin(restoredAt);

            assertThat(task(database).purge(server, NOW)).isEqualTo(1);
            assertThat(storedReplayIds(database)).containsExactly("before-the-restore");

            assertThat(task(database).purge(server, restoredAt.plus(RestoredDatabaseMarker.PROTECTION))).isEqualTo(1);
        }
    }

    private ReplayRetentionTask task(SqlTestDatabase database) {
        JooqReplayRepository replays = new JooqReplayRepository(database.dsl(), database.jsonColumns(), database.dialect(), database.childRows());
        JooqPunishmentRepository punishments = new JooqPunishmentRepository(database.dsl(), database.unitOfWork(),
            database.insertIfAbsent(), database.upserts(), database.childRows(), database.jsonColumns());
        ReplayRetentionSettingsService settings = mock(ReplayRetentionSettingsService.class);
        when(settings.getReplayRetentionSettings(server)).thenReturn(new ReplayRetentionSettings(true, 10));
        StorageDeletionService storage = mock(StorageDeletionService.class);
        doAnswer(invocation -> {
            UnitFrame.requireWrite();
            List<String> keys = List.copyOf(invocation.<Collection<String>>getArgument(1));
            database.unitOfWork().afterCommit(() -> deletedObjects.addAll(keys));
            return null;
        }).when(storage).deleteWithUnit(any(), anyCollection());
        JooqTicketMediaRepository ticketMedia = new JooqTicketMediaRepository(database.dsl(), database.insertIfAbsent());
        JooqMediaShareRepository shares = new JooqMediaShareRepository(database.dsl());
        List<MediaHold> holds = List.of(new OpenTicketMediaHold(ticketMedia),
            new ActivePunishmentMediaHold(ticketMedia, punishments, database.clock()),
            new OpenShareMediaHold(shares, database.clock()));
        MediaDeletionService deletion = new MediaDeletionService(List.of(new ReplayRecords(replays)), ticketMedia, shares,
            holds, storage, database.unitOfWork(), mock(ApplicationEventPublisher.class));
        return new ReplayRetentionTask(settings, replays, new MediaRetentionSweep(deletion,
            new TimedDrain(TimedDrain.DEFAULT_BATCH_SIZE, 1_000, Duration.ofMinutes(2), () -> 0L, () -> true)), new RestoredDatabaseMarker(dataDirectory));
    }

    private static List<String> storedReplayIds(SqlTestDatabase database) {
        return database.dsl().select(REPLAYS.ID).from(REPLAYS).fetch(REPLAYS.ID);
    }

    private static final class Seed {
        private static final String PLAYER_ID = "player";

        private final SqlTestDatabase database;

        private Seed(SqlTestDatabase database) {
            this.database = database;
            PlayersRecord player = new PlayersRecord();
            player.setId(PLAYER_ID);
            player.setMinecraftUuid("3f8c9c5a-6b6e-4f2c-9b7f-1a2b3c4d5e6f");
            player.setUsername("Player");
            player.setUsernameLower("player");
            player.setCreatedAt(NOW);
            database.unitOfWork().write(() -> database.dsl().insertInto(PLAYERS).set(player).execute());
        }

        static String keyOf(String replayId) {
            return "modl/replays/" + replayId + ".modlreplay";
        }

        void replay(String id, Instant createdAt) {
            ReplaysRecord replay = new ReplaysRecord();
            replay.setId(id);
            replay.setStatus(MediaStatus.COMPLETE.id());
            replay.setStorageKey(keyOf(id));
            replay.setFileSize(1L);
            replay.setCreatedAt(createdAt);
            database.unitOfWork().write(() -> database.dsl().insertInto(REPLAYS).set(replay).execute());
        }

        void replayWithTicket(String id, String ticketStatus) {
            replay(id, EXPIRED);
            TicketsRecord ticket = new TicketsRecord();
            ticket.setId("ticket-" + id);
            ticket.setType("report");
            ticket.setStatus(ticketStatus);
            ticket.setPublicAccessKey("access-" + id);
            ticket.setCreatedAt(EXPIRED);
            ticket.setUpdatedAt(EXPIRED);
            TicketMediaRecord media = new TicketMediaRecord();
            media.setTicketId(ticket.getId());
            media.setMediaKind(MediaKind.REPLAY.id());
            media.setMediaId(id);
            media.setAttachedAt(EXPIRED);
            database.unitOfWork().write(() -> {
                database.dsl().insertInto(TICKETS).set(ticket).execute();
                database.dsl().insertInto(TICKET_MEDIA).set(media).execute();
            });
        }

        void replayWithPunishment(String id, @Nullable String status, @Nullable Instant startedAt, @Nullable Long durationMs,
                                  Instant activeUntil) {
            replayWithTicket(id, "closed");
            PunishmentsRecord punishment = new PunishmentsRecord();
            punishment.setId(id);
            punishment.setPlayerId(PLAYER_ID);
            punishment.setTypeOrdinal(2);
            punishment.setIssuedAt(EXPIRED);
            punishment.setStatus(status);
            punishment.setStartedAt(startedAt);
            punishment.setDurationMs(durationMs);
            punishment.setEnforcementCategory("BAN");
            punishment.setActiveUntilAt(activeUntil);
            database.unitOfWork().write(() -> {
                database.dsl().insertInto(PUNISHMENTS).set(punishment).execute();
                database.dsl().insertInto(PUNISHMENT_TICKETS).set(new PunishmentTicketsRecord(id, "ticket-" + id)).execute();
            });
        }

        void modification(String punishmentId, PunishmentModificationType type) {
            PunishmentModificationsRecord modification = new PunishmentModificationsRecord(
                punishmentId, 1, "modification", type.name(), "Staff", null, "reason", null, null, null, NOW);
            database.unitOfWork().write(() -> database.dsl().insertInto(PUNISHMENT_MODIFICATIONS).set(modification).execute());
        }
    }
}
