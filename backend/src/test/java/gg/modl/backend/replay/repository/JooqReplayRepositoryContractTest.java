package gg.modl.backend.replay.repository;

import static gg.modl.backend.database.jooq.Tables.REPLAYS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.failure.ValueTooLongException;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.retention.MediaCursor;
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
import java.util.Locale;
import java.util.Map;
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
            ReplayDocument replay = replay("replay", MediaStatus.COMPLETE, NOW, "modl/replays/replay.modlreplay");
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
    void statusesAreStoredUnderTheNamesOlderVersionsWrote(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            database.unitOfWork().write(() -> {
                for (MediaStatus status : MediaStatus.values()) {
                    repository.insert(replay(status.name().toLowerCase(Locale.ROOT), status, NOW, null));
                }
            });

            assertThat(database.dsl().select(REPLAYS.ID, REPLAYS.STATUS).from(REPLAYS).fetchMap(REPLAYS.ID, REPLAYS.STATUS))
                .isEqualTo(Map.of("pending", "PENDING", "complete", "COMPLETE", "failed", "FAILED"));
        }
    }

    @SqlContractTest
    void theLastLabelSubmissionReplacesTheOnesBefore(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            database.unitOfWork().write(() -> repository.insert(replay("replay", MediaStatus.COMPLETE, NOW, "key")));
            assertThat(repository.findById("replay")).get().extracting(ReplayDocument::getLabels).isNull();
            ReplayLabel later = label();
            later.setVerdict("legit");

            assertThat(saveLabels(database, repository, "replay", label())).isTrue();
            assertThat(repository.findById("replay")).get().extracting(ReplayDocument::getLabels).isEqualTo(List.of(label()));
            assertThat(saveLabels(database, repository, "replay", later)).isTrue();
            assertThat(repository.findById("replay")).get().extracting(ReplayDocument::getLabels).isEqualTo(List.of(later));

            assertThat(saveLabels(database, repository, "missing", label())).isFalse();
            assertThat(saveLabels(database, repository, "x".repeat(TextLimits.limit(REPLAYS.ID) + 1), label())).isFalse();
        }
    }

    @SqlContractTest
    void aSharedFileIsRecordedOnceReplacedOnlyByItsKnownKeyAndListedUntilItIsCleared(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            database.unitOfWork().write(() -> {
                for (String id : List.of("a", "b", "c", "without")) {
                    repository.insert(replay(id, MediaStatus.COMPLETE, NOW, "key-" + id));
                }
            });

            assertThat(setShareKey(database, repository, "a", null, "shared-1")).isTrue();
            assertThat(setShareKey(database, repository, "a", null, "shared-2")).isFalse();
            assertThat(setShareKey(database, repository, "a", "other", "shared-2")).isFalse();
            assertThat(setShareKey(database, repository, "a", "shared-1", "shared-2")).isTrue();
            assertThat(repository.findById("a")).get().satisfies(stored -> {
                assertThat(stored.getShareStorageKey()).isEqualTo("shared-2");
                assertThat(stored.getStorageKey()).isEqualTo("key-a");
            });
            assertThat(repository.findByStorageKeys(List.of("shared-2"))).isEmpty();

            setShareKey(database, repository, "c", null, "shared-c");
            setShareKey(database, repository, "b", null, "shared-b");
            assertThat(repository.findIdsWithShareFile(null, 2)).containsExactly("a", "b");
            assertThat(repository.findIdsWithShareFile("b", 2)).containsExactly("c");

            assertThat(database.unitOfWork().write(() -> repository.clearShareStorageKey("a"))).contains("shared-2");
            assertThat(database.unitOfWork().write(() -> repository.clearShareStorageKey("a"))).isEmpty();
            assertThat(repository.findIdsWithShareFile(null, 10)).containsExactly("b", "c");
        }
    }

    @SqlContractTest
    void lockingForDeletionReturnsTheReplaysThatStillExistInKeyOrder(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            List<String> ids = IntStream.range(0, 501).mapToObj(index -> "replay-%03d".formatted(index)).toList();
            database.unitOfWork().write(() -> ids.forEach(id ->
                repository.insert(replay(id, MediaStatus.COMPLETE, NOW, "key-" + id))));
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
            database.unitOfWork().write(() -> repository.insert(replay("replay", MediaStatus.PENDING, NOW, "key")));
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
            assertThat(repository.findById("replay")).get().extracting(ReplayDocument::getStatus).isEqualTo(MediaStatus.PENDING);
            assertThat(claim(database, repository, new MediaUploadClaim("missing", NOW.plusSeconds(120)), NOW)).isFalse();
        }
    }

    @SqlContractTest
    void aReleasedClaimCanBeTakenAgainAtOnce(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            database.unitOfWork().write(() -> repository.insert(replay("replay", MediaStatus.PENDING, NOW, "key")));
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
                repository.insert(replay("complete", MediaStatus.PENDING, NOW, "key-complete"));
                repository.insert(replay("failed", MediaStatus.PENDING, NOW, "key-failed"));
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
                assertThat(stored.getStatus()).isEqualTo(MediaStatus.COMPLETE);
                assertThat(stored.getFileSize()).isEqualTo(1234);
                assertThat(stored.getStorageKey()).isEqualTo("key-rewritten");
                assertThat(stored.getFormatVersion()).isEqualTo(5);
            });
            assertThat(repository.findById("failed")).get().extracting(ReplayDocument::getStatus).isEqualTo(MediaStatus.FAILED);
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
                    replay("old-" + index, MediaStatus.COMPLETE, NOW.minusSeconds(index + 1), "key-" + index)));
                repository.insert(replay("a", MediaStatus.PENDING, NOW, "key-a"));
                repository.insert(replay("b", MediaStatus.FAILED, NOW, "key-b"));
                ReplayDocument other = replay("other", MediaStatus.COMPLETE, NOW.plusSeconds(1), "key-other");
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
    void onlyCompleteReplaysBeforeTheCutoffExpireWithOrWithoutAFile(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            Instant expired = NOW.minusMillis(1);
            database.unitOfWork().write(() -> {
                repository.insert(replay("complete", MediaStatus.COMPLETE, expired, "key-complete"));
                repository.insert(replay("failed", MediaStatus.FAILED, expired, "key-failed"));
                repository.insert(replay("pending", MediaStatus.PENDING, expired, "key-pending"));
                repository.insert(replay("at-cutoff", MediaStatus.COMPLETE, NOW, "key-cutoff"));
                repository.insert(replay("no-key", MediaStatus.COMPLETE, expired, null));
            });

            assertThat(repository.findCompletedBefore(NOW, null, 10)).extracting(ReplayDocument::getId)
                .containsExactly("complete", "no-key");
        }
    }

    @SqlContractTest
    void unusableReplaysAreTheFailedAndPendingRowsBeforeTheCutoffThatNoValidationHolds(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqReplayRepository repository = repository(database);
            Instant cutoff = NOW.minusSeconds(3600);
            Instant old = NOW.minusSeconds(7200);
            database.unitOfWork().write(() -> {
                repository.insert(replay("abandoned", MediaStatus.PENDING, old, "key-abandoned"));
                repository.insert(replay("abandoned-no-key", MediaStatus.PENDING, old, null));
                repository.insert(replay("recent", MediaStatus.PENDING, NOW, "key-recent"));
                repository.insert(replay("failed", MediaStatus.FAILED, old, "key-failed"));
                repository.insert(replay("failed-recently", MediaStatus.FAILED, NOW, "key-failed-recently"));
                repository.insert(replay("complete", MediaStatus.COMPLETE, old, "key-complete"));
                repository.insert(replay("validating", MediaStatus.PENDING, old, "key-validating"));
                repository.insert(replay("lease-after-cutoff", MediaStatus.PENDING, old, "key-after"));
                repository.insert(replay("lease-before-cutoff", MediaStatus.PENDING, old, "key-before"));
            });
            claim(database, repository, new MediaUploadClaim("validating", NOW.plusSeconds(120)), NOW);
            claim(database, repository, new MediaUploadClaim("lease-after-cutoff", NOW.minusSeconds(60)), NOW.minusSeconds(180));
            claim(database, repository, new MediaUploadClaim("lease-before-cutoff", NOW.minusSeconds(5400)), NOW.minusSeconds(5520));

            assertThat(repository.findUnusable(cutoff, null, 10)).extracting(ReplayDocument::getId)
                .containsExactly("abandoned", "abandoned-no-key", "failed", "lease-before-cutoff");
            assertThat(repository.findUnusable(cutoff, new MediaCursor(old, "abandoned-no-key"), 1)).extracting(ReplayDocument::getId)
                .containsExactly("failed");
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
                    repository.insert(replay(id, MediaStatus.COMPLETE, older, "key-" + id));
                }
                repository.insert(replay("0", MediaStatus.COMPLETE, newer, "key-0"));
            });

            List<String> seen = new ArrayList<>();
            MediaCursor cursor = null;
            List<ReplayDocument> page;
            do {
                page = repository.findCompletedBefore(NOW, cursor, 2);
                page.forEach(replay -> seen.add(replay.getId()));
                if (!page.isEmpty()) {
                    cursor = new MediaCursor(page.getLast().getCreatedAt(), page.getLast().getId());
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
                ids.forEach(id -> repository.insert(replay(id, MediaStatus.COMPLETE, NOW, "key-" + id)));
                repository.insert(replay("kept", MediaStatus.COMPLETE, NOW, "key-kept"));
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
            ReplayDocument replay = replay("replay", MediaStatus.PENDING, NOW, "key");
            replay.setTargetName("x".repeat(TextLimits.limit(REPLAYS.TARGET_NAME) + 1));

            assertThatThrownBy(() -> database.unitOfWork().write(() -> repository.insert(replay)))
                .isInstanceOf(ValueTooLongException.class);
        }
    }

    private static boolean saveLabels(SqlTestDatabase database, JooqReplayRepository repository, String replayId, ReplayLabel label) {
        return database.unitOfWork().write(() -> repository.saveLabels(replayId, List.of(label)));
    }

    private static boolean setShareKey(SqlTestDatabase database, JooqReplayRepository repository, String replayId,
                                       @Nullable String replacedKey, String storageKey) {
        return database.unitOfWork().write(() -> repository.setShareStorageKey(replayId, replacedKey, storageKey));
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

    private static ReplayDocument replay(String id, MediaStatus status, Instant createdAt, @Nullable String storageKey) {
        ReplayDocument replay = new ReplayDocument();
        replay.setId(id);
        replay.setStatus(status);
        replay.setTargetUuid(TARGET);
        replay.setCreatedAt(createdAt);
        replay.setStorageKey(storageKey);
        return replay;
    }
}
