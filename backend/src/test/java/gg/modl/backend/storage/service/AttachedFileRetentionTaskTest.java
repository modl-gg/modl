package gg.modl.backend.storage.service;

import static gg.modl.backend.database.jooq.Tables.HOMEPAGE_CARDS;
import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_ARTICLES;
import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_CATEGORIES;
import static gg.modl.backend.database.jooq.Tables.PLAYER_NOTES;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENT_FILES;
import static gg.modl.backend.database.jooq.Tables.SETTINGS;
import static gg.modl.backend.database.jooq.Tables.STORAGE_FILES;
import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static gg.modl.backend.database.jooq.Tables.TICKET_FILES;
import static gg.modl.backend.punishment.repository.PunishmentStore.BAN;
import static gg.modl.backend.punishment.repository.PunishmentStore.KICK;
import static gg.modl.backend.punishment.repository.PunishmentStore.change;
import static gg.modl.backend.punishment.repository.PunishmentStore.draft;
import static gg.modl.backend.ticket.TicketHarness.reply;
import static gg.modl.backend.ticket.TicketHarness.ticket;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.backup.RestoredDatabaseMarker;
import gg.modl.backend.database.unit.WriteAttemptHook;
import gg.modl.backend.infrastructure.scheduling.BulkWorkPause;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentEvidence;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentNote;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.repository.PunishmentPatch;
import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.settings.DataRetentionSettings;
import gg.modl.backend.retention.settings.DataRetentionSettingsService;
import gg.modl.backend.storage.StorageContractFixture;
import gg.modl.backend.storage.UploadOrigin;
import gg.modl.backend.storage.repository.AttachedFileRepository;
import gg.modl.backend.storage.repository.JooqAttachedFileRepository;
import gg.modl.backend.storage.repository.StorageFile;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.JooqTicketRepository;
import gg.modl.backend.ticket.repository.TicketHeaderPatch;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class AttachedFileRetentionTaskTest {
    private static final Instant START = StorageContractFixture.START;
    private static final Duration PERIOD = Duration.ofDays(90);
    private static final Instant PERIOD_OVER = START.plus(PERIOD).plusMillis(1);
    private static final String FILE = "modl_instance/ticket/shot.png";
    private static final String PLAYER = "p1";

    @TempDir
    Path directory;

    private final DataRetentionSettings settings = DataRetentionSettings.defaults();

    @SqlContractTest
    void aFileGoesNinetyDaysAfterItsTicketClosedAndTheTicketStays(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory, new RetryInjection())) {
            store(storage, FILE);
            JooqTicketRepository tickets = tickets(storage.database());
            tickets.insertIfAbsent(ticket("T-1").replies(List.of(withFile("r1", FILE))).build());
            AttachedFileRetentionTask task = task(storage);
            Instant closed = START.plus(Duration.ofDays(200));

            assertThat(task.purge(storage.server(), closed)).isZero();
            tickets.updateHeader("T-1", 0, TicketHeaderPatch.builder().updatedAt(closed).status(TicketStatus.CLOSED).build());
            assertThat(task.purge(storage.server(), closed.plus(PERIOD))).isZero();
            assertThat(storage.hasFile(FILE)).isTrue();

            assertThat(task.purge(storage.server(), closed.plus(PERIOD).plusMillis(1))).isEqualTo(1);

            assertThat(storage.hasFile(FILE)).isFalse();
            assertThat(storage.database().dsl().fetchCount(TICKET_FILES)).isZero();
            assertThat(tickets.findById("T-1")).get().extracting(found -> found.getReplies().size()).isEqualTo(1);
            assertThat(storage.total().bytes()).isZero();
            verify(storage.objectStorage()).deleteAll(List.of(FILE));
        }
    }

    @SqlContractTest
    void aReopenedTicketKeepsItsFilesAndCountsFromItsNextClosing(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            store(storage, FILE);
            JooqTicketRepository tickets = tickets(storage.database());
            tickets.insertIfAbsent(closed("T-1").replies(List.of(withFile("r1", FILE))).build());
            Instant reopened = START.plus(Duration.ofDays(80));
            Instant closedAgain = START.plus(Duration.ofDays(100));

            tickets.updateHeader("T-1", 0, TicketHeaderPatch.builder().updatedAt(reopened).status(TicketStatus.OPEN).build());
            assertThat(task(storage).purge(storage.server(), PERIOD_OVER)).isZero();
            tickets.updateHeader("T-1", 1, TicketHeaderPatch.builder().updatedAt(closedAgain).status(TicketStatus.CLOSED).build());
            assertThat(task(storage).purge(storage.server(), closedAgain.plus(PERIOD))).isZero();

            assertThat(task(storage).purge(storage.server(), closedAgain.plus(PERIOD).plusMillis(1))).isEqualTo(1);
        }
    }

    @SqlContractTest
    void filesInTextNotesAndFormsAreFoundWhereverTheTicketNamesThem(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            List<String> keys = IntStream.range(0, 7).mapToObj(index -> "modl_instance/ticket/" + index + ".png").toList();
            keys.forEach(key -> store(storage, key));
            JooqTicketRepository tickets = tickets(storage.database());
            tickets.insertIfAbsent(ticket("T-1")
                .formData(Map.of("proof", List.of(url(keys.get(0)))))
                .replies(List.of(reply("r1").content("[shot](" + url(keys.get(1)) + ")").build()))
                .notes(List.of(TicketNote.builder().text("see " + url(keys.get(2)) + ".").issuerName("Mod").date(START).build()))
                .build());
            tickets.appendReply("T-1", withFile("r2", keys.get(3)), START);
            tickets.appendReply("T-1", reply("r3").content(url(keys.get(3)) + " " + url(keys.get(4))).build(), START);
            tickets.appendNote("T-1", TicketNote.builder().text("note").issuerName("Mod").date(START)
                .attachments(List.of(Map.of("url", url(keys.get(5))))).build(), START);
            tickets.updateHeader("T-1", 0, TicketHeaderPatch.builder().updatedAt(START).formData(Map.of("proof", url(keys.get(6)))).build());
            tickets.appendReply("T-1", withFile("r4", "modl_instance/ticket/never-stored.png"), START);

            assertThat(storage.database().dsl().select(TICKET_FILES.STORAGE_KEY).from(TICKET_FILES).fetch(TICKET_FILES.STORAGE_KEY))
                .containsExactlyInAnyOrderElementsOf(keys);
            assertThat(task(storage).purge(storage.server(), PERIOD_OVER.plus(PERIOD))).isZero();
        }
    }

    @SqlContractTest
    void evidenceStaysWhileItsPunishmentIsInForceOrHasNotStarted(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory, new RetryInjection())) {
            PunishmentStore store = PunishmentStore.on(storage.database());
            store.addPlayer(PLAYER);
            long day = Duration.ofDays(1).toMillis();
            issue(storage, store, "permanent", BAN, null, START, null);
            issue(storage, store, "waiting", BAN, day, null, "Unstarted");
            issue(storage, store, "expired", BAN, day, START, null);
            issue(storage, store, "pardoned", BAN, null, START, null);
            issue(storage, store, "kick", KICK, null, START, null);
            Instant pardonedAt = START.plus(Duration.ofDays(30));
            store.punishments().appendModification("pardoned", store.version("pardoned"),
                change("m1", PunishmentModificationType.MANUAL_PARDON.name(), pardonedAt, null),
                PunishmentPatch.NONE, List.of());

            assertThat(task(storage).purge(storage.server(), START.plus(PERIOD))).isZero();

            assertThat(task(storage).purge(storage.server(), PERIOD_OVER)).isEqualTo(1);
            assertThat(storage.hasFile(evidenceOf("kick"))).isFalse();

            assertThat(task(storage).purge(storage.server(), PERIOD_OVER.plus(Duration.ofDays(1)))).isEqualTo(1);
            assertThat(storage.hasFile(evidenceOf("expired"))).isFalse();

            assertThat(task(storage).purge(storage.server(), pardonedAt.plus(PERIOD))).isZero();
            assertThat(task(storage).purge(storage.server(), pardonedAt.plus(PERIOD).plusMillis(1))).isEqualTo(1);
            assertThat(storage.hasFile(evidenceOf("pardoned"))).isFalse();

            assertThat(task(storage).purge(storage.server(), START.plus(Duration.ofDays(3650)))).isZero();
            assertThat(storage.hasFile(evidenceOf("permanent"))).isTrue();
            assertThat(storage.hasFile(evidenceOf("waiting"))).isTrue();
            assertThat(store.punishment("expired").getEvidence()).hasSize(1);
        }
    }

    @SqlContractTest
    void aPunishmentHoldsTheFilesOfTheTicketsLinkedToIt(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            store(storage, FILE);
            tickets(storage.database()).insertIfAbsent(closed("T-1").replies(List.of(withFile("r1", FILE))).build());
            PunishmentStore store = PunishmentStore.on(storage.database());
            store.addPlayer(PLAYER);
            long hundredDays = Duration.ofDays(100).toMillis();
            store.issue(PLAYER, draft("PUN-1", BAN, hundredDays, START, null), ResolvedCategory.BAN);
            store.punishments().attachTicket("PUN-1", "T-1", note("linked"));
            Instant ended = START.plusMillis(hundredDays);

            assertThat(task(storage).purge(storage.server(), PERIOD_OVER)).isZero();
            assertThat(task(storage).purge(storage.server(), ended.plus(PERIOD))).isZero();
            assertThat(task(storage).purge(storage.server(), ended.plus(PERIOD).plusMillis(1))).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aFileUsedTwiceStaysUntilItsLastUseEnded(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            store(storage, FILE);
            tickets(storage.database()).insertIfAbsent(closed("T-1").replies(List.of(withFile("r1", FILE))).build());
            PunishmentStore store = PunishmentStore.on(storage.database());
            store.addPlayer(PLAYER);
            store.issue(PLAYER, draft("PUN-1", BAN, null, START, null), ResolvedCategory.BAN);
            store.punishments().appendEvidence("PUN-1", List.of(evidence(FILE, START)), null);

            assertThat(task(storage).purge(storage.server(), PERIOD_OVER)).isZero();

            Instant pardonedAt = PERIOD_OVER;
            store.punishments().appendModification("PUN-1", store.version("PUN-1"),
                change("m1", PunishmentModificationType.MANUAL_PARDON.name(), pardonedAt, null),
                PunishmentPatch.NONE, List.of());
            assertThat(task(storage).purge(storage.server(), pardonedAt.plus(PERIOD).plusMillis(1))).isEqualTo(1);
            assertThat(storage.database().dsl().fetchCount(PUNISHMENT_FILES)).isZero();
        }
    }

    @SqlContractTest
    void anOldFileAddedToAnEndedPunishmentGetsAFullPeriodAgain(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            store(storage, FILE);
            PunishmentStore store = PunishmentStore.on(storage.database());
            store.addPlayer(PLAYER);
            store.issue(PLAYER, draft("PUN-1", BAN, 1L, START, null), ResolvedCategory.BAN);
            Instant added = START.plus(Duration.ofDays(89));
            store.punishments().appendEvidence("PUN-1", List.of(evidence(FILE, added)), note("again " + url(FILE)));

            assertThat(task(storage).purge(storage.server(), added.plus(PERIOD))).isZero();
            assertThat(task(storage).purge(storage.server(), added.plus(PERIOD).plusMillis(1))).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aFileNamedByATextWithoutAnEndStays(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            List<String> keys = List.of("article", "category", "card", "button", "setting", "note").stream()
                .map(name -> "modl_instance/ticket/" + name + ".png").toList();
            keys.forEach(key -> store(storage, key));
            store(storage, FILE);
            SqlTestDatabase database = storage.database();
            PunishmentStore.on(database).addPlayer(PLAYER);
            database.unitOfWork().write(() -> {
                database.dsl().insertInto(KNOWLEDGEBASE_CATEGORIES).set(KNOWLEDGEBASE_CATEGORIES.ID, "c1")
                    .set(KNOWLEDGEBASE_CATEGORIES.NAME, "Rules").set(KNOWLEDGEBASE_CATEGORIES.SLUG, "rules")
                    .set(KNOWLEDGEBASE_CATEGORIES.DESCRIPTION, url(keys.get(1))).set(KNOWLEDGEBASE_CATEGORIES.ORDINAL, 0)
                    .set(KNOWLEDGEBASE_CATEGORIES.CREATED_AT, START).set(KNOWLEDGEBASE_CATEGORIES.UPDATED_AT, START).execute();
                database.dsl().insertInto(KNOWLEDGEBASE_ARTICLES).set(KNOWLEDGEBASE_ARTICLES.ID, "a1")
                    .set(KNOWLEDGEBASE_ARTICLES.CATEGORY_ID, "c1").set(KNOWLEDGEBASE_ARTICLES.TITLE, "Rules")
                    .set(KNOWLEDGEBASE_ARTICLES.SLUG, "rules").set(KNOWLEDGEBASE_ARTICLES.CONTENT, "![map](" + url(keys.get(0)) + ")")
                    .set(KNOWLEDGEBASE_ARTICLES.ORDINAL, 0).set(KNOWLEDGEBASE_ARTICLES.IS_VISIBLE, true)
                    .set(KNOWLEDGEBASE_ARTICLES.CREATED_AT, START).set(KNOWLEDGEBASE_ARTICLES.UPDATED_AT, START).execute();
                database.dsl().insertInto(HOMEPAGE_CARDS).set(HOMEPAGE_CARDS.ID, "h1").set(HOMEPAGE_CARDS.TITLE, "Map")
                    .set(HOMEPAGE_CARDS.DESCRIPTION, url(keys.get(2))).set(HOMEPAGE_CARDS.ACTION_URL, url(keys.get(3)))
                    .set(HOMEPAGE_CARDS.ORDINAL, 0).set(HOMEPAGE_CARDS.IS_ENABLED, true)
                    .set(HOMEPAGE_CARDS.CREATED_AT, START).set(HOMEPAGE_CARDS.UPDATED_AT, START).execute();
                database.dsl().insertInto(SETTINGS).set(SETTINGS.TYPE, "quickResponses")
                    .set(SETTINGS.DATA_JSON, "{\"message\":\"See " + url(keys.get(4)) + "\"}").set(SETTINGS.VERSION, 1L)
                    .set(SETTINGS.UPDATED_AT, START).execute();
                database.dsl().insertInto(PLAYER_NOTES).set(PLAYER_NOTES.PLAYER_ID, PLAYER).set(PLAYER_NOTES.SEQ, 1)
                    .set(PLAYER_NOTES.ID, "n1").set(PLAYER_NOTES.BODY, url(keys.get(5)) + ".").set(PLAYER_NOTES.CREATED_AT, START).execute();
            });

            assertThat(task(storage).purge(storage.server(), PERIOD_OVER)).isEqualTo(1);

            assertThat(storage.hasFile(FILE)).isFalse();
            assertThat(keys).allMatch(storage::hasFile);
        }
    }

    @SqlContractTest
    void aLinkSavedAfterTheFilesWereReadStillKeepsItsFile(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            store(storage, FILE);
            SqlTestDatabase database = storage.database();
            tickets(database).insertIfAbsent(ticket("T-1").build());
            JooqAttachedFileRepository files = new JooqAttachedFileRepository(database.dsl(), database.childRows()) {
                @Override
                public List<String> lockForDeletion(List<String> keys) {
                    tickets(database).appendReply("T-1", withFile("r1", FILE), START);
                    return super.lockForDeletion(keys);
                }
            };

            assertThat(task(storage, files).purge(storage.server(), PERIOD_OVER)).isZero();
            assertThat(storage.hasFile(FILE)).isTrue();
        }
    }

    @SqlContractTest
    void filesOfARestoredDatabaseAreProtected(DialectTarget target) throws IOException {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            settings.setAttachedFileDays(1);
            store(storage, FILE);
            Instant restoredAt = START.plus(Duration.ofDays(5));
            store(storage, "modl_instance/ticket/later.png", restoredAt);
            new RestoredDatabaseMarker(directory).begin(restoredAt);

            assertThat(task(storage).purge(storage.server(), restoredAt.plus(Duration.ofDays(3)))).isEqualTo(1);
            assertThat(storage.hasFile(FILE)).isTrue();

            assertThat(task(storage).purge(storage.server(), restoredAt.plus(RestoredDatabaseMarker.PROTECTION))).isEqualTo(1);
            assertThat(storage.hasFile(FILE)).isFalse();
        }
    }

    @SqlContractTest
    void quotingAFileAgainRestartsItsDays(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            store(storage, FILE);
            JooqTicketRepository tickets = tickets(storage.database());
            tickets.insertIfAbsent(closed("T-1").replies(List.of(withFile("r1", FILE))).build());
            Instant again = START.plus(Duration.ofDays(80));
            tickets.appendNote("T-1", TicketNote.builder().text(url(FILE)).issuerName("Mod").date(again).build(), again);
            tickets.appendReply("T-1", withFile("r2", FILE), START);

            assertThat(task(storage).purge(storage.server(), again.plus(PERIOD))).isZero();
            assertThat(task(storage).purge(storage.server(), again.plus(PERIOD).plusMillis(1))).isEqualTo(1);
        }
    }

    @SqlContractTest
    void theReasonsOfAPunishmentAndTheSubjectOfATicketHoldTheirFiles(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            List<String> keys = List.of("reason", "pardon", "subject", "renamed").stream()
                .map(name -> "modl_instance/evidence/" + name + ".png").toList();
            keys.forEach(key -> store(storage, key));
            PunishmentStore store = PunishmentStore.on(storage.database());
            store.addPlayer(PLAYER);
            Punishment punishment = draft("PUN-1", BAN, null, START, null);
            punishment.data().setReason(url(keys.get(0)));
            store.issue(PLAYER, punishment, ResolvedCategory.BAN);
            store.punishments().appendModification("PUN-1", store.version("PUN-1"),
                new PunishmentModification("m1", PunishmentModificationType.MANUAL_DURATION_CHANGE.name(), START, "Mod", null,
                    url(keys.get(1)), null, null, null), PunishmentPatch.NONE, List.of());
            JooqTicketRepository tickets = tickets(storage.database());
            tickets.insertIfAbsent(ticket("T-1").subject(url(keys.get(2))).build());
            tickets.updateHeader("T-1", 0, TicketHeaderPatch.builder().updatedAt(START).subject(url(keys.get(3))).build());

            assertThat(task(storage).purge(storage.server(), PERIOD_OVER)).isZero();
        }
    }

    @SqlContractTest
    void anAppealIsHeldByItsPunishmentWithoutAnyOtherLink(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            store(storage, FILE);
            PunishmentStore store = PunishmentStore.on(storage.database());
            store.addPlayer(PLAYER);
            store.issue(PLAYER, draft("PUN-1", BAN, null, START, null), ResolvedCategory.BAN);
            tickets(storage.database()).insertIfAbsent(closed("T-1").replies(List.of(withFile("r1", FILE))).build());
            storage.database().unitOfWork().write(() -> storage.database().dsl().update(TICKETS)
                .set(TICKETS.APPEAL_PUNISHMENT_ID, "PUN-1").execute());

            assertThat(task(storage).purge(storage.server(), PERIOD_OVER)).isZero();

            storage.database().unitOfWork().write(() -> storage.database().dsl().update(TICKETS)
                .setNull(TICKETS.APPEAL_PUNISHMENT_ID).execute());
            assertThat(task(storage).purge(storage.server(), PERIOD_OVER)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void neededFilesNeverOpenAWriteUnit(DialectTarget target) {
        AtomicInteger writes = new AtomicInteger();
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory, new WriteAttemptHook() {
            @Override
            public void beforeCommit(int attempt) {
                writes.incrementAndGet();
            }
        })) {
            store(storage, FILE);
            tickets(storage.database()).insertIfAbsent(ticket("T-1").replies(List.of(withFile("r1", FILE))).build());
            int before = writes.get();
            assertThat(before).isPositive();

            assertThat(task(storage).purge(storage.server(), PERIOD_OVER)).isZero();

            assertThat(writes).hasValue(before);
        }
    }

    @SqlContractTest
    void aFileStoredLaterThanItsTicketClosedCountsFromWhenItWasStored(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            Instant imported = START.plus(Duration.ofDays(900));
            store(storage, FILE, imported);
            tickets(storage.database()).insertIfAbsent(closed("T-1").replies(List.of(withFile("r1", FILE))).build());

            assertThat(task(storage).purge(storage.server(), imported.plus(PERIOD))).isZero();
            assertThat(task(storage).purge(storage.server(), imported.plus(PERIOD).plusMillis(1))).isEqualTo(1);
        }
    }

    @SqlContractTest
    void nothingIsDeletedWhenFilesAreKeptForeverOrBelongElsewhere(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            storage.file("modl_instance/article/kept.png", 1);
            storage.files().insertIfAbsent(new StorageFile("modl_instance/ticket/waiting.png", "waiting.png", 1, "image/png", "ticket", START),
                UploadOrigin.ANONYMOUS, PERIOD_OVER.plusSeconds(1));
            assertThat(task(storage).purge(storage.server(), PERIOD_OVER)).isZero();

            store(storage, FILE);
            settings.setAttachedFilesExpire(false);
            assertThat(task(storage).purge(storage.server(), PERIOD_OVER)).isZero();

            verify(storage.objectStorage(), never()).deleteAll(anyCollection());
            assertThat(storage.database().dsl().fetchCount(STORAGE_FILES)).isEqualTo(3);
        }
    }

    @SqlContractTest
    void pagesOfNeededFilesDoNotStarveTheOnesBehindThem(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            int needed = AttachedFileRetentionTask.PAGE_SIZE * 2;
            List<Object> attachments = IntStream.range(0, needed).<Object>mapToObj(index -> url("modl_instance/ticket/" + index)).toList();
            storage.database().unitOfWork().write(() -> {
                IntStream.range(0, needed).forEach(index -> store(storage, "modl_instance/ticket/" + index));
                tickets(storage.database()).insertIfAbsent(ticket("T-1").formData(Map.of("files", attachments)).build());
            });
            store(storage, "modl_instance/evidence/free.png", START.plusMillis(1));

            assertThat(task(storage).purge(storage.server(), PERIOD_OVER.plusMillis(1))).isEqualTo(1);

            assertThat(storage.database().dsl().fetchCount(STORAGE_FILES)).isEqualTo(needed);
        }
    }

    private AttachedFileRetentionTask task(StorageContractFixture storage) {
        return task(storage, new JooqAttachedFileRepository(storage.database().dsl(), storage.database().childRows()));
    }

    private AttachedFileRetentionTask task(StorageContractFixture storage, AttachedFileRepository files) {
        DataRetentionSettingsService service = mock(DataRetentionSettingsService.class);
        when(service.getDataRetentionSettings(any())).thenReturn(settings);
        return new AttachedFileRetentionTask(service, files, storage.deletion(), new RestoredDatabaseMarker(directory),
            storage.database().unitOfWork(), TimedDrain.pausedBy(BulkWorkPause.NEVER));
    }

    private static void issue(StorageContractFixture storage, PunishmentStore store, String id, int type, @Nullable Long duration,
                              @Nullable Instant started, @Nullable String status) {
        store(storage, evidenceOf(id));
        Punishment punishment = draft(id, type, duration, started, status);
        punishment.getEvidence().add(evidence(evidenceOf(id), START));
        store.issue(PLAYER, punishment, type == KICK ? ResolvedCategory.NONE : ResolvedCategory.BAN);
        assertThat(storage.database().dsl().fetchExists(PUNISHMENTS, PUNISHMENTS.ID.eq(id))).isTrue();
    }

    private static JooqTicketRepository tickets(SqlTestDatabase database) {
        return new JooqTicketRepository(database.dsl(), database.unitOfWork(), database.insertIfAbsent(), database.upserts(), database.childRows(),
            database.jsonColumns());
    }

    private static Ticket.TicketBuilder closed(String id) {
        return ticket(id).status(TicketStatus.CLOSED);
    }

    private static TicketReply withFile(String id, String key) {
        return reply(id).attachments(List.of(Map.of("url", url(key), "fileName", "shot.png"))).build();
    }

    private static PunishmentEvidence evidence(String key, Instant at) {
        return new PunishmentEvidence(null, url(key), "file", "Mod", null, at, "shot.png", "image/png", 1L);
    }

    private static PunishmentNote note(String text) {
        return new PunishmentNote("note-" + text.hashCode(), text, START, "Mod", null);
    }

    private static String evidenceOf(String punishmentId) {
        return "modl_instance/evidence/" + punishmentId + "/clip.mp4";
    }

    private static String url(String key) {
        return "/v1/storage/objects/" + key;
    }

    private static void store(StorageContractFixture storage, String key) {
        store(storage, key, START);
    }

    private static void store(StorageContractFixture storage, String key, Instant at) {
        storage.files().insertIfAbsent(new StorageFile(key, "shot.png", 1, "image/png", StorageKeyUtils.recordedCategory(key), at),
            UploadOrigin.AUTHENTICATED, null);
    }
}
