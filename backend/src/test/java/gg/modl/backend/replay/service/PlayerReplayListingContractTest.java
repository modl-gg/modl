package gg.modl.backend.replay.service;

import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static gg.modl.backend.database.jooq.Tables.TICKET_MEDIA;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.jooq.tables.records.TicketMediaRecord;
import gg.modl.backend.database.jooq.tables.records.TicketsRecord;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.MediaStorageFixture;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.dto.PlayerReplayResponse;
import gg.modl.backend.replay.repository.JooqReplayRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.repository.JooqTicketMediaRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class PlayerReplayListingContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final String PLAYER = "3f8c9c5a-6b6e-4f2c-9b7f-1a2b3c4d5e6f";
    private static final String OTHER = "11111111-2222-4333-8444-555555555555";

    private final Server server = TestServers.server("server", "admin@example.com");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aReplayAttachedToATicketOfThePlayerIsListedWithItsOwnDetails(DialectTarget target) {
        try (Fixture fixture = new Fixture(TicketHarness.start(target, dataDirectory))) {
            fixture.replay("attached", OTHER, MediaStatus.COMPLETE, NOW.minusSeconds(60), true);
            fixture.ticket("report", PLAYER, null, NOW, "attached");

            assertThat(fixture.listing().listPlayerReplays(server, PLAYER)).containsExactly(new PlayerReplayResponse("attached", OTHER,
                "Target", "1.21.4", 4_096L, NOW.minusSeconds(60), MediaStatus.COMPLETE, "/v1/panel/replays/attached/file"));
        }
    }

    @SqlContractTest
    void aReplayFoundAsTargetAndThroughSeveralTicketsIsListedOnce(DialectTarget target) {
        try (Fixture fixture = new Fixture(TicketHarness.start(target, dataDirectory))) {
            fixture.replay("both", PLAYER, MediaStatus.COMPLETE, NOW, true);
            fixture.ticket("filed", PLAYER, null, NOW, "both");
            fixture.ticket("reported", OTHER, PLAYER, NOW.plusSeconds(1), "both");

            assertThat(fixture.listing().listPlayerReplays(server, PLAYER.toUpperCase(Locale.ROOT)))
                .extracting(PlayerReplayResponse::replayId).containsExactly("both");
        }
    }

    @SqlContractTest
    void aCompleteReplayWithoutItsFileIsLeftOutHoweverItWasFoundWhileAPendingOneIsListed(DialectTarget target) {
        try (Fixture fixture = new Fixture(TicketHarness.start(target, dataDirectory))) {
            fixture.replay("gone", PLAYER, MediaStatus.COMPLETE, NOW, false);
            fixture.replay("gone-attached", OTHER, MediaStatus.COMPLETE, NOW, false);
            fixture.replay("pending-attached", OTHER, MediaStatus.PENDING, NOW, false);
            fixture.ticket("first", PLAYER, null, NOW, "gone-attached");
            fixture.ticket("second", PLAYER, null, NOW, "pending-attached");

            assertThat(fixture.listing().listPlayerReplays(server, PLAYER)).singleElement().satisfies(replay -> {
                assertThat(replay.replayId()).isEqualTo("pending-attached");
                assertThat(replay.status()).isEqualTo(MediaStatus.PENDING);
                assertThat(replay.replayUrl()).isNull();
            });
        }
    }

    @SqlContractTest
    void replaysAreNewestFirstByTheirOwnTimeWithTheIdAsTieBreak(DialectTarget target) {
        try (Fixture fixture = new Fixture(TicketHarness.start(target, dataDirectory))) {
            fixture.replay("a", PLAYER, MediaStatus.COMPLETE, NOW.minusSeconds(10), true);
            fixture.replay("b", OTHER, MediaStatus.COMPLETE, NOW.minusSeconds(10), true);
            fixture.replay("newest", OTHER, MediaStatus.COMPLETE, NOW, true);
            fixture.replay("oldest", PLAYER, MediaStatus.COMPLETE, NOW.minusSeconds(20), true);
            fixture.ticket("first", PLAYER, null, NOW.minusSeconds(5), "newest");
            fixture.ticket("second", PLAYER, null, NOW, "b");

            assertThat(fixture.listing().listPlayerReplays(server, PLAYER)).extracting(PlayerReplayResponse::replayId)
                .containsExactly("newest", "b", "a", "oldest");
        }
    }

    private final class Fixture implements AutoCloseable {
        private final TicketHarness tickets;
        private final MediaStorageFixture storage;
        private final JooqReplayRepository replays;

        private Fixture(TicketHarness tickets) {
            this.tickets = tickets;
            SqlTestDatabase database = tickets.database();
            storage = new MediaStorageFixture(database);
            replays = new JooqReplayRepository(database.dsl(), database.jsonColumns(), database.dialect(), database.childRows());
        }

        PlayerReplayListingService listing() {
            SqlTestDatabase database = tickets.database();
            return new PlayerReplayListingService(replays, tickets.tickets(),
                new JooqTicketMediaRepository(database.dsl(), database.insertIfAbsent()), storage.metadata());
        }

        void replay(String id, String targetUuid, MediaStatus status, Instant createdAt, boolean stored) {
            ReplayDocument replay = new ReplayDocument();
            replay.setId(id);
            replay.setTargetUuid(targetUuid);
            replay.setTargetName("Target");
            replay.setMcVersion("1.21.4");
            replay.setFileSize(4_096L);
            replay.setStatus(status);
            replay.setCreatedAt(createdAt);
            replay.setStorageKey("modl_instance/replays/" + id + ".modlreplay");
            if (stored) {
                storage.store(server, replay.getStorageKey(), id.getBytes(StandardCharsets.UTF_8));
            }
            tickets.database().unitOfWork().write(() -> replays.insert(replay));
        }

        void ticket(String id, String creatorUuid, @Nullable String reportedUuid, Instant createdAt, String replayId) {
            TicketsRecord ticket = new TicketsRecord();
            ticket.setId(id);
            ticket.setType("report");
            ticket.setStatus("open");
            ticket.setPublicAccessKey("access-" + id);
            ticket.setCreatorUuid(creatorUuid);
            ticket.setReportedPlayerUuid(reportedUuid);
            ticket.setCreatedAt(createdAt);
            ticket.setUpdatedAt(createdAt);
            TicketMediaRecord media = new TicketMediaRecord();
            media.setTicketId(id);
            media.setMediaKind(MediaKind.REPLAY.id());
            media.setMediaId(replayId);
            media.setAttachedAt(createdAt);
            SqlTestDatabase database = tickets.database();
            database.unitOfWork().write(() -> {
                database.dsl().insertInto(TICKETS).set(ticket).execute();
                database.dsl().insertInto(TICKET_MEDIA).set(media).execute();
            });
        }

        @Override
        public void close() {
            tickets.close();
        }
    }
}
