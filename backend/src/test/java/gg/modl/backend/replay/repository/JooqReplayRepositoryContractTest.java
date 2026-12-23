package gg.modl.backend.replay.repository;

import static gg.modl.backend.database.jooq.Tables.REPLAYS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.database.TextLimits;
import gg.modl.backend.database.ValueTooLongException;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.data.ReplayLabel.CheatDetail;
import gg.modl.backend.replay.data.ReplayLabel.TimeRange;
import gg.modl.backend.replay.data.ReplayLabel;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class JooqReplayRepositoryContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final String TARGET = "3f8c9c5a-6b6e-4f2c-9b7f-1a2b3c4d5e6f";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aReplayRoundTripsWithItsNestedLabels(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            ReplayDocument replay = replay("replay", ReplayDocument.STATUS_COMPLETE, NOW, "modl/replays/replay.modlreplay");
            replay.setMcVersion("1.21.11");
            replay.setTargetName("Target");
            replay.setFileSize(4096);
            replay.setLabels(List.of(label()));

            database.unitOfWork().write(() -> repository.insert(replay));

            assertThat(repository.findById("replay")).contains(replay);
            assertThat(repository.findById("missing")).isEmpty();
        }
    }

    @SqlContractTest
    void onlyTheFirstLabelSubmissionIsStored(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            database.unitOfWork().write(() -> repository.insert(replay("replay", ReplayDocument.STATUS_COMPLETE, NOW, "key")));
            assertThat(repository.findById("replay")).get().extracting(ReplayDocument::getLabels).isNull();
            ReplayLabel later = label();
            later.setVerdict("legit");

            assertThat(database.unitOfWork().write(() -> repository.labelIfUnlabeled("replay", List.of(label()))).booleanValue()).isTrue();
            assertThat(database.unitOfWork().write(() -> repository.labelIfUnlabeled("replay", List.of(later))).booleanValue()).isFalse();

            assertThat(repository.findById("replay")).get().extracting(ReplayDocument::getLabels).isEqualTo(List.of(label()));
            assertThat(database.unitOfWork().write(() -> repository.labelIfUnlabeled("missing", List.of(label()))).booleanValue()).isFalse();
            String overlong = "x".repeat(TextLimits.limit(REPLAYS.ID) + 1);
            assertThat(database.unitOfWork().write(() -> repository.labelIfUnlabeled(overlong, List.of(label()))).booleanValue()).isFalse();
        }
    }

    @SqlContractTest
    void aReplayStoredWithAnEmptyLabelListCanStillBeLabeled(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            ReplayDocument replay = replay("replay", ReplayDocument.STATUS_COMPLETE, NOW, "key");
            replay.setLabels(List.of());
            database.unitOfWork().write(() -> repository.insert(replay));

            assertThat(database.unitOfWork().write(() -> repository.labelIfUnlabeled("replay", List.of(label()))).booleanValue()).isTrue();
            assertThat(repository.findById("replay")).get().extracting(ReplayDocument::getLabels).isEqualTo(List.of(label()));
        }
    }

    @SqlContractTest
    void lockingForDeletionReturnsTheReplaysThatStillExistInKeyOrder(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            List<String> ids = IntStream.range(0, 501).mapToObj(index -> "replay-%03d".formatted(index)).toList();
            database.unitOfWork().write(() -> ids.forEach(id ->
                repository.insert(replay(id, ReplayDocument.STATUS_COMPLETE, NOW, "key-" + id))));
            List<String> requested = new ArrayList<>(ids.reversed());
            requested.add("missing");
            requested.add(ids.getFirst());
            requested.add("x".repeat(TextLimits.limit(REPLAYS.ID) + 1));

            List<ReplayDocument> locked = database.unitOfWork().write(() -> repository.lockForDeletion(requested));

            assertThat(locked).extracting(ReplayDocument::getId).containsExactlyElementsOf(ids);
            assertThat(locked.getFirst().getStorageKey()).isEqualTo("key-" + ids.getFirst());
            assertThat(database.unitOfWork().write(() -> repository.lockForDeletion(List.of()))).isEmpty();
            assertThatThrownBy(() -> repository.lockForDeletion(ids)).isInstanceOf(IllegalStateException.class);
        }
    }

    @SqlContractTest
    void onlyOneConfirmClaimsAPendingUploadUntilItsLeaseRunsOut(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            database.unitOfWork().write(() -> repository.insert(replay("replay", ReplayDocument.STATUS_PENDING, NOW, "key")));
            MediaUploadClaim first = new MediaUploadClaim("replay", NOW.plusSeconds(120));
            MediaUploadClaim second = new MediaUploadClaim("replay", NOW.plusSeconds(130));
            MediaUploadClaim afterLease = new MediaUploadClaim("replay", NOW.plusSeconds(240));

            assertThat(claim(database, repository, first, NOW)).isTrue();
            assertThat(claim(database, repository, second, NOW.plusSeconds(10))).isFalse();
            assertThat(claim(database, repository, afterLease, NOW.plusSeconds(120))).isTrue();

            assertThat(database.unitOfWork().write(() -> repository.holdClaim(first)).booleanValue()).isFalse();
            assertThat(database.unitOfWork().write(() -> repository.holdClaim(afterLease)).booleanValue()).isTrue();
            assertThat(database.unitOfWork().write(() -> repository.completeUpload(first, new UploadedFile("key", 1), 5)).booleanValue()).isFalse();
            assertThat(database.unitOfWork().write(() -> repository.failUpload(first)).booleanValue()).isFalse();
            assertThat(database.unitOfWork().write(() -> repository.releaseUpload(first)).booleanValue()).isFalse();
            assertThat(repository.findById("replay")).get().extracting(ReplayDocument::getStatus).isEqualTo(ReplayDocument.STATUS_PENDING);
            assertThat(claim(database, repository, new MediaUploadClaim("missing", NOW.plusSeconds(120)), NOW)).isFalse();
        }
    }

    @SqlContractTest
    void aReleasedClaimCanBeTakenAgainAtOnce(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            database.unitOfWork().write(() -> repository.insert(replay("replay", ReplayDocument.STATUS_PENDING, NOW, "key")));
            MediaUploadClaim first = new MediaUploadClaim("replay", NOW.plusSeconds(120));
            claim(database, repository, first, NOW);

            assertThat(database.unitOfWork().write(() -> repository.releaseUpload(first)).booleanValue()).isTrue();

            assertThat(claim(database, repository, new MediaUploadClaim("replay", NOW.plusSeconds(121)), NOW.plusSeconds(1))).isTrue();
        }
    }

    @SqlContractTest
    void onlyTheClaimHolderCompletesOrFailsAndASettledUploadIsNeverClaimed(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            database.unitOfWork().write(() -> {
                repository.insert(replay("complete", ReplayDocument.STATUS_PENDING, NOW, "key-complete"));
                repository.insert(replay("failed", ReplayDocument.STATUS_PENDING, NOW, "key-failed"));
            });
            MediaUploadClaim completing = new MediaUploadClaim("complete", NOW.plusSeconds(120));
            MediaUploadClaim failing = new MediaUploadClaim("failed", NOW.plusSeconds(120));
            claim(database, repository, completing, NOW);
            claim(database, repository, failing, NOW);
            assertThat(repository.findById("complete")).get().extracting(ReplayDocument::getFormatVersion).isNull();

            assertThat(database.unitOfWork().write(() -> repository.completeUpload(completing, new UploadedFile("key-rewritten", 1234), 5)).booleanValue()).isTrue();
            assertThat(database.unitOfWork().write(() -> repository.failUpload(failing)).booleanValue()).isTrue();
            assertThat(database.unitOfWork().write(() -> repository.completeUpload(completing, new UploadedFile("key-complete", 1), 5)).booleanValue()).isFalse();
            assertThat(database.unitOfWork().write(() -> repository.failUpload(failing)).booleanValue()).isFalse();

            assertThat(repository.findById("complete")).get().satisfies(stored -> {
                assertThat(stored.getStatus()).isEqualTo(ReplayDocument.STATUS_COMPLETE);
                assertThat(stored.getFileSize()).isEqualTo(1234);
                assertThat(stored.getStorageKey()).isEqualTo("key-rewritten");
                assertThat(stored.getFormatVersion()).isEqualTo(5);
            });
            assertThat(repository.findById("failed")).get().extracting(ReplayDocument::getStatus).isEqualTo(ReplayDocument.STATUS_FAILED);
            Instant later = NOW.plusSeconds(600);
            assertThat(claim(database, repository, new MediaUploadClaim("complete", later.plusSeconds(120)), later)).isFalse();
            assertThat(claim(database, repository, new MediaUploadClaim("failed", later.plusSeconds(120)), later)).isFalse();
        }
    }

    private static boolean claim(SqlTestDatabase database, JooqReplayRepository repository, MediaUploadClaim claim, Instant now) {
        return database.unitOfWork().write(() -> repository.claimUpload(claim, now));
    }

    @SqlContractTest
    void aPlayersReplaysAreNewestFirstWithAStableTieBreakAndAtMostOneHundred(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            database.unitOfWork().write(() -> {
                IntStream.range(0, 105).forEach(index -> repository.insert(
                    replay("old-" + index, ReplayDocument.STATUS_COMPLETE, NOW.minusSeconds(index + 1), "key-" + index)));
                repository.insert(replay("a", ReplayDocument.STATUS_PENDING, NOW, "key-a"));
                repository.insert(replay("b", ReplayDocument.STATUS_FAILED, NOW, "key-b"));
                ReplayDocument other = replay("other", ReplayDocument.STATUS_COMPLETE, NOW.plusSeconds(1), "key-other");
                other.setTargetUuid("11111111-2222-3333-4444-555555555555");
                repository.insert(other);
            });

            List<ReplayDocument> listed = repository.findByTargetUuid(TARGET, 1000);

            assertThat(listed).hasSize(100);
            assertThat(listed.subList(0, 3)).extracting(ReplayDocument::getId).containsExactly("b", "a", "old-0");
            assertThat(repository.findByTargetUuid(TARGET, 2)).extracting(ReplayDocument::getId).containsExactly("b", "a");
        }
    }

    @SqlContractTest
    void finishedReplaysBeforeTheCutoffExpireSplitByStoredObject(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            Instant expired = NOW.minusMillis(1);
            database.unitOfWork().write(() -> {
                repository.insert(replay("complete", ReplayDocument.STATUS_COMPLETE, expired, "key-complete"));
                repository.insert(replay("failed", ReplayDocument.STATUS_FAILED, expired, "key-failed"));
                repository.insert(replay("pending", ReplayDocument.STATUS_PENDING, expired, "key-pending"));
                repository.insert(replay("at-cutoff", ReplayDocument.STATUS_COMPLETE, NOW, "key-cutoff"));
                repository.insert(replay("no-key", ReplayDocument.STATUS_FAILED, expired, null));
                repository.insert(replay("empty-key", ReplayDocument.STATUS_COMPLETE, expired, ""));
                repository.insert(replay("validating", ReplayDocument.STATUS_PENDING, expired, "key-validating"));
            });
            claim(database, repository, new MediaUploadClaim("validating", NOW.plusSeconds(120)), NOW);

            assertThat(repository.findExpiredWithStorageKey(NOW, null, 10)).extracting(ReplayDocument::getId)
                .containsExactly("complete", "failed");
            assertThat(repository.findExpiredWithMissingStorageKey(NOW, null, 10)).extracting(ReplayDocument::getId)
                .containsExactly("empty-key", "no-key");
        }
    }

    @SqlContractTest
    void abandonedUploadsAreThePendingRowsBeforeTheCutoffThatNoValidationHolds(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            Instant cutoff = NOW.minusSeconds(3600);
            Instant old = NOW.minusSeconds(7200);
            database.unitOfWork().write(() -> {
                repository.insert(replay("abandoned", ReplayDocument.STATUS_PENDING, old, "key-abandoned"));
                repository.insert(replay("abandoned-no-key", ReplayDocument.STATUS_PENDING, old, null));
                repository.insert(replay("recent", ReplayDocument.STATUS_PENDING, NOW, "key-recent"));
                repository.insert(replay("complete", ReplayDocument.STATUS_COMPLETE, old, "key-complete"));
                repository.insert(replay("validating", ReplayDocument.STATUS_PENDING, old, "key-validating"));
                repository.insert(replay("lease-after-cutoff", ReplayDocument.STATUS_PENDING, old, "key-after"));
                repository.insert(replay("lease-before-cutoff", ReplayDocument.STATUS_PENDING, old, "key-before"));
            });
            claim(database, repository, new MediaUploadClaim("validating", NOW.plusSeconds(120)), NOW);
            claim(database, repository, new MediaUploadClaim("lease-after-cutoff", NOW.minusSeconds(60)), NOW.minusSeconds(180));
            claim(database, repository, new MediaUploadClaim("lease-before-cutoff", NOW.minusSeconds(5400)), NOW.minusSeconds(5520));

            assertThat(repository.findAbandonedUploads(cutoff, null, 10)).extracting(ReplayDocument::getId)
                .containsExactly("abandoned", "abandoned-no-key", "lease-before-cutoff");
        }
    }

    @SqlContractTest
    void expiredPagesContinueAfterEqualTimestampsWithoutGapsOrRepeats(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            Instant older = NOW.minusSeconds(20);
            Instant newer = NOW.minusSeconds(10);
            database.unitOfWork().write(() -> {
                for (String id : List.of("e", "c", "a", "d", "b")) {
                    repository.insert(replay(id, ReplayDocument.STATUS_COMPLETE, older, "key-" + id));
                }
                repository.insert(replay("0", ReplayDocument.STATUS_FAILED, newer, "key-0"));
            });

            List<String> seen = new ArrayList<>();
            ReplayCursor cursor = null;
            List<ReplayDocument> page;
            do {
                page = repository.findExpiredWithStorageKey(NOW, cursor, 2);
                page.forEach(replay -> seen.add(replay.getId()));
                if (!page.isEmpty()) {
                    cursor = new ReplayCursor(page.getLast().getCreatedAt(), page.getLast().getId());
                }
            } while (!page.isEmpty());

            assertThat(seen).containsExactly("a", "b", "c", "d", "e", "0");
        }
    }

    @SqlContractTest
    void lookupAndDeletionAcceptMoreThanOneChunk(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            List<String> ids = IntStream.range(0, 501).mapToObj(index -> "replay-" + index).toList();
            database.unitOfWork().write(() -> {
                ids.forEach(id -> repository.insert(replay(id, ReplayDocument.STATUS_COMPLETE, NOW, "key-" + id)));
                repository.insert(replay("kept", ReplayDocument.STATUS_COMPLETE, NOW, "key-kept"));
            });

            assertThat(repository.findByStorageKeys(ids.stream().map(id -> "key-" + id).toList()))
                .extracting(ReplayDocument::getId)
                .containsExactlyInAnyOrderElementsOf(ids);
            assertThat(repository.findByStorageKeys(List.of())).isEmpty();

            assertThat(database.unitOfWork().write(() -> repository.deleteByIds(ids)).longValue()).isEqualTo(501);

            assertThat(database.dsl().select(REPLAYS.ID).from(REPLAYS).fetch(REPLAYS.ID)).containsExactly("kept");
            assertThat(database.unitOfWork().write(() -> repository.deleteByIds(List.of())).longValue()).isZero();
        }
    }

    @SqlContractTest
    void anOverlongTargetNameIsRejected(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            ReplayDocument replay = replay("replay", ReplayDocument.STATUS_PENDING, NOW, "key");
            replay.setTargetName("x".repeat(TextLimits.limit(REPLAYS.TARGET_NAME) + 1));

            assertThatThrownBy(() -> database.unitOfWork().write(() -> repository.insert(replay)))
                .isInstanceOf(ValueTooLongException.class);
        }
    }

    private static JooqReplayRepository repository(SqlTestDatabase database) {
        return new JooqReplayRepository(database.dsl(), database.jsonColumns(), database.dialect(), database.childRows());
    }

    private static ReplayLabel label() {
        TimeRange range = new TimeRange();
        range.setStartMs(100);
        range.setEndMs(2500);
        CheatDetail cheat = new CheatDetail();
        cheat.setType("fly.$.vertical");
        cheat.setTimeRanges(List.of(range));
        ReplayLabel label = new ReplayLabel();
        label.setUuid(TARGET);
        label.setPlayerName("Target");
        label.setVerdict("cheating");
        label.setConfidence(87);
        label.setCheats(List.of(cheat));
        label.setNotes("clearly flying 🪶");
        return label;
    }

    private static ReplayDocument replay(String id, String status, Instant createdAt, @Nullable String storageKey) {
        ReplayDocument replay = new ReplayDocument();
        replay.setId(id);
        replay.setStatus(status);
        replay.setTargetUuid(TARGET);
        replay.setCreatedAt(createdAt);
        replay.setStorageKey(storageKey);
        return replay;
    }
}
