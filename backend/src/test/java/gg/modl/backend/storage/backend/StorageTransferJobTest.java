package gg.modl.backend.storage.backend;

import static gg.modl.backend.storage.backend.StorageTestBackends.put;
import static gg.modl.backend.storage.backend.StorageTestBackends.read;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.storage.ListedObject;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.OwnershipMarker;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.StorageUnreachableException;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.local.UploadSigner;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StorageTransferJobTest {
    private static final Instant NOW = Instant.parse("2026-11-22T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String A = StorageNamespace.KEY_PREFIX + "tickets/T-1/a.txt";
    private static final String B = StorageNamespace.KEY_PREFIX + "evidence/E-1/b.txt";

    @TempDir
    Path sourceRoot;
    @TempDir
    Path targetRoot;

    private LocalObjectStorage source;
    private LocalObjectStorage target;
    private InMemoryStorageTransfers transfers;
    private final List<Duration> sleeps = new ArrayList<>();

    @BeforeEach
    void setUp() {
        source = StorageTestBackends.local(sourceRoot);
        target = StorageTestBackends.local(targetRoot);
        transfers = new InMemoryStorageTransfers();
        put(source, A, "alpha");
        put(source, B, "beta");
        source.createOwnershipMarker(StorageNamespace.NAME, "owner");
    }

    @Test
    void everyFileIsCopiedVerifiedAndCounted() throws InterruptedException {
        StorageTransfer done = run(startedLongAgo(), () -> false).orElseThrow();

        assertThat(sleeps).isEmpty();
        assertThat(done.state()).isEqualTo(StorageTransferState.DONE);
        assertThat(done.counts().copiedObjects()).isEqualTo(2);
        assertThat(done.counts().copiedBytes()).isEqualTo("alpha".length() + "beta".length());
        assertThat(read(target, A)).isEqualTo("alpha");
        assertThat(read(target, B)).isEqualTo("beta");
        assertThat(target.exists(OwnershipMarker.key(StorageNamespace.NAME))).isFalse();
        assertThat(source.exists(A)).isTrue();
    }

    @Test
    void aResumedCopySkipsWhatAlreadyArrived() throws InterruptedException {
        put(target, A, "alpha");

        StorageTransfer done = run(startedLongAgo(), () -> false).orElseThrow();

        assertThat(done.counts().copiedObjects()).isEqualTo(1);
        assertThat(done.counts().skippedObjects()).isEqualTo(1);
    }

    @Test
    void aRetryKeepsCountingWhatTheEarlierRunCopiedAsCopied() throws InterruptedException {
        put(target, A, "alpha");
        StorageTransfer failed = startedLongAgo()
            .progressed(new StorageTransfer.TransferCounts(1, "alpha".length(), 0, 1), "b.txt failed", NOW)
            .finished(StorageTransferState.FAILED, NOW);
        transfers.save(failed);
        StorageTransfer retried = failed.restarted(NOW);
        transfers.save(retried);

        StorageTransfer done = run(retried, () -> false).orElseThrow();

        assertThat(retried.counts()).isEqualTo(new StorageTransfer.TransferCounts(1, "alpha".length(), 0, 0));
        assertThat(done.state()).isEqualTo(StorageTransferState.DONE);
        assertThat(done.counts()).isEqualTo(new StorageTransfer.TransferCounts(2, "alpha".length() + "beta".length(), 0, 0));
    }

    @Test
    void aCopyResumedAfterARestartKeepsItsCountsAndStillTellsWhatWasAlreadyThere() throws InterruptedException {
        String c = StorageNamespace.KEY_PREFIX + "tickets/T-2/c.txt";
        put(source, c, "gamma");
        put(target, A, "alpha");
        put(target, B, "beta");
        StorageTransfer interrupted = startedLongAgo()
            .progressed(new StorageTransfer.TransferCounts(1, "alpha".length(), 1, 0), null, NOW);
        transfers.save(interrupted);

        StorageTransfer done = run(interrupted, () -> false).orElseThrow();

        assertThat(done.counts()).isEqualTo(new StorageTransfer.TransferCounts(2, "alpha".length() + "gamma".length(), 1, 0));
    }

    @Test
    void aCopyResumedAfterARestartCountsFilesThatWereThereBeforeTheMoveButNotReachedYet() throws InterruptedException {
        put(target, A, "alpha");
        put(target, B, "beta");
        StorageTransfer interrupted = startedLongAgo()
            .progressed(new StorageTransfer.TransferCounts(1, "alpha".length(), 0, 0), null, NOW);
        transfers.save(interrupted);

        StorageTransfer done = run(interrupted, () -> false).orElseThrow();

        assertThat(done.counts()).isEqualTo(new StorageTransfer.TransferCounts(1, "alpha".length(), 1, 0));
    }

    @Test
    void aDifferentFileUnderTheSameNameFailsTheCopyInsteadOfBeingOverwritten() throws InterruptedException {
        put(target, A, "something else");

        StorageTransfer failed = run(startedLongAgo(), () -> false).orElseThrow();

        assertThat(failed.state()).isEqualTo(StorageTransferState.FAILED);
        assertThat(failed.counts().failedObjects()).isEqualTo(1);
        assertThat(failed.lastError()).contains(A);
        assertThat(read(target, A)).isEqualTo("something else");
    }

    @Test
    void aFreshCopyWithNoOpenUploadsFinishesOnceTheSwitchHasSettled() throws InterruptedException {
        StorageTransfer fresh = StorageTransfer.started("t-1", StorageType.LOCAL, StorageType.LOCAL, NOW);
        transfers.insert(fresh);
        AdvancingClock clock = new AdvancingClock(NOW);
        String late = StorageNamespace.KEY_PREFIX + "tickets/T-9/late.txt";

        StorageTransfer done = new StorageTransferJob(route(), fresh, transfers, cutoff -> false, clock, () -> false, duration -> {
            sleeps.add(duration);
            put(source, late, "late");
            clock.advance(duration);
        }, this::settled).run().orElseThrow();

        assertThat(sleeps).containsExactly(StorageTransferJob.GRANTS_BEFORE_SWITCH);
        assertThat(done.state()).isEqualTo(StorageTransferState.DONE);
        assertThat(read(target, late)).isEqualTo("late");
    }

    @Test
    void theCountsOfEveryPassAddUpInsteadOfStartingOver() throws InterruptedException {
        StorageTransfer fresh = StorageTransfer.started("t-1", StorageType.LOCAL, StorageType.LOCAL, NOW);
        transfers.insert(fresh);
        AdvancingClock clock = new AdvancingClock(NOW);
        String late = StorageNamespace.KEY_PREFIX + "tickets/T-9/late.txt";

        StorageTransfer done = new StorageTransferJob(route(), fresh, transfers, cutoff -> false, clock, () -> false, duration -> {
            put(source, late, "late");
            clock.advance(duration);
        }, this::settled).run().orElseThrow();

        assertThat(done.counts().copiedObjects()).isEqualTo(3);
        assertThat(done.counts().skippedObjects()).isZero();
    }

    @Test
    void theLastPassWaitsUntilEveryUploadGrantedBeforeTheSwitchHasLanded() throws InterruptedException {
        StorageTransfer fresh = StorageTransfer.started("t-1", StorageType.LOCAL, StorageType.LOCAL, NOW);
        transfers.insert(fresh);
        AdvancingClock clock = new AdvancingClock(NOW);
        String slow = StorageNamespace.KEY_PREFIX + "tickets/T-8/slow.txt";
        List<Instant> asked = new ArrayList<>();
        PreSwitchUploads uploads = cutoff -> {
            asked.add(cutoff);
            return clock.instant().isBefore(NOW.plus(Duration.ofMinutes(25)));
        };

        StorageTransfer done = new StorageTransferJob(route(), fresh, transfers, uploads, clock, () -> false, duration -> {
            sleeps.add(duration);
            clock.advance(duration);
            if (!clock.instant().isBefore(NOW.plus(Duration.ofMinutes(24))) && !source.exists(slow)) {
                put(source, slow, "slow");
            }
        }, this::settled).run().orElseThrow();

        assertThat(done.state()).isEqualTo(StorageTransferState.DONE);
        assertThat(read(target, slow)).isEqualTo("slow");
        assertThat(sleeps).contains(StorageTransferJob.UPLOAD_RECHECK);
        assertThat(asked).allSatisfy(cutoff -> assertThat(cutoff).isEqualTo(NOW.plus(StorageTransferJob.GRANTS_BEFORE_SWITCH)));
    }

    @Test
    void aLaterPassOverFilesThatAlreadyArrivedDoesNotSaveProgressForEachFile() throws InterruptedException {
        put(target, A, "alpha");
        put(target, B, "beta");
        for (int index = 0; index < 48; index++) {
            String key = StorageNamespace.KEY_PREFIX + "tickets/T-" + index + "/file.txt";
            put(source, key, "file");
            put(target, key, "file");
        }
        StorageTransfer fresh = StorageTransfer.started("t-1", StorageType.LOCAL, StorageType.LOCAL, NOW);
        transfers.insert(fresh);
        AdvancingClock clock = new AdvancingClock(NOW);

        StorageTransfer done = new StorageTransferJob(route(), fresh, transfers, cutoff -> false, clock, () -> false,
            clock::advance, this::settled).run().orElseThrow();

        assertThat(done.state()).isEqualTo(StorageTransferState.DONE);
        assertThat(done.counts().skippedObjects()).isEqualTo(50);
        assertThat(transfers.saves()).isEqualTo(5);
    }

    @Test
    void aFileDeletedWhileItWasBeingCopiedDoesNotComeBackInTheNewStorage() throws InterruptedException {
        LocalObjectStorage deletingSource = new LocalObjectStorage(sourceRoot, new UploadSigner(() -> "signing-key"), CLOCK) {
            @Override
            public InputStream read(String key) {
                InputStream data = super.read(key);
                if (key.equals(A)) {
                    try {
                        byte[] bytes = data.readAllBytes();
                        data.close();
                        delete(A);
                        return new ByteArrayInputStream(bytes);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
                return data;
            }
        };
        StorageRoute.Migrating deleting = new StorageRoute.Migrating(StorageType.LOCAL, deletingSource, StorageType.LOCAL, target);

        StorageTransfer done = new StorageTransferJob(deleting, startedLongAgo(), transfers, cutoff -> false, CLOCK, () -> false,
            sleeps::add, this::settled).run().orElseThrow();

        assertThat(done.state()).isEqualTo(StorageTransferState.DONE);
        assertThat(target.exists(A)).isFalse();
        assertThat(read(target, B)).isEqualTo("beta");
    }

    @Test
    void aFileThatFailsOnceIsCopiedOnTheSecondTry() throws InterruptedException {
        AtomicInteger writes = new AtomicInteger();
        LocalObjectStorage flaky = new LocalObjectStorage(targetRoot, new UploadSigner(() -> "signing-key"), CLOCK) {
            @Override
            public void write(String key, InputStream data, long contentLength, String contentType) {
                if (writes.getAndIncrement() == 0) {
                    throw new IllegalStateException("connection reset");
                }
                super.write(key, data, contentLength, contentType);
            }
        };

        StorageTransfer done = runTo(flaky).orElseThrow();

        assertThat(done.state()).isEqualTo(StorageTransferState.DONE);
        assertThat(done.counts().copiedObjects()).isEqualTo(2);
        assertThat(done.counts().failedObjects()).isZero();
        assertThat(sleeps).containsExactly(StorageTransferJob.FILE_RETRY_PAUSE);
        assertThat(read(target, A)).isEqualTo("alpha");
        assertThat(read(target, B)).isEqualTo("beta");
    }

    @Test
    void anUnreachableTargetStopsTheCopyAfterOneRetryWithAReadableCause() throws InterruptedException {
        AtomicInteger stats = new AtomicInteger();
        LocalObjectStorage unreachable = new LocalObjectStorage(targetRoot, new UploadSigner(() -> "signing-key"), CLOCK) {
            @Override
            public Optional<StoredObject> stat(String key) {
                stats.incrementAndGet();
                throw new StorageUnreachableException("The S3 endpoint could not be reached: Read timed out",
                    new IllegalStateException("Unable to execute HTTP request"));
            }
        };

        StorageTransfer failed = runTo(unreachable).orElseThrow();

        assertThat(failed.state()).isEqualTo(StorageTransferState.FAILED);
        assertThat(failed.counts().failedObjects()).isEqualTo(1);
        assertThat(failed.lastError()).isEqualTo("The S3 endpoint could not be reached: Read timed out");
        assertThat(stats).hasValue(2);
        assertThat(sleeps).containsExactly(StorageTransferJob.FILE_RETRY_PAUSE);
    }

    @Test
    void filesThatKeepFailingStopTheCopyInsteadOfTryingEveryRemainingFile() throws InterruptedException {
        for (int index = 0; index < 5; index++) {
            put(source, StorageNamespace.KEY_PREFIX + "tickets/T-" + (index + 10) + "/file.txt", "file");
        }
        AtomicInteger writes = new AtomicInteger();
        LocalObjectStorage refusing = new LocalObjectStorage(targetRoot, new UploadSigner(() -> "signing-key"), CLOCK) {
            @Override
            public void write(String key, InputStream data, long contentLength, String contentType) {
                writes.incrementAndGet();
                throw new IllegalStateException("AccessDenied");
            }
        };

        StorageTransfer failed = runTo(refusing).orElseThrow();

        assertThat(failed.state()).isEqualTo(StorageTransferState.FAILED);
        assertThat(failed.counts().failedObjects()).isEqualTo(StorageTransferJob.FAILED_IN_A_ROW_TO_STOP);
        assertThat(writes).hasValue(2 * StorageTransferJob.FAILED_IN_A_ROW_TO_STOP);
        assertThat(failed.lastError()).endsWith(": AccessDenied");
    }

    @Test
    void aCopyThatThrowsEndsAsFailedSoItCanBeRetried() throws InterruptedException {
        PreSwitchUploads unavailable = cutoff -> {
            throw new IllegalStateException("database briefly unavailable");
        };

        StorageTransfer failed = new StorageTransferJob(route(), startedLongAgo(), transfers, unavailable, CLOCK, () -> false,
            sleeps::add, this::settled).run().orElseThrow();

        assertThat(failed.state()).isEqualTo(StorageTransferState.FAILED);
        assertThat(failed.lastError()).contains("database briefly unavailable");
        assertThat(transfers.latest()).hasValueSatisfying(row -> assertThat(row.state()).isEqualTo(StorageTransferState.FAILED));
    }

    @Test
    void progressThatCannotBeSavedIsNotReportedAsAFailedListing() throws InterruptedException {
        StorageTransfer transfer = startedLongAgo();
        transfers.failOnce();

        StorageTransfer failed = run(transfer, () -> false).orElseThrow();

        assertThat(failed.state()).isEqualTo(StorageTransferState.FAILED);
        assertThat(failed.lastError()).startsWith("The copy stopped: ").contains("database busy");
        assertThat(failed.counts().failedObjects()).isZero();
    }

    @Test
    void aSourceThatCannotBeListedFailsTheCopyInsteadOfFinishingIt() throws InterruptedException {
        LocalObjectStorage unreadable = new LocalObjectStorage(sourceRoot, new UploadSigner(() -> "signing-key"), CLOCK) {
            @Override
            public Stream<ListedObject> list(String prefix) {
                return super.list(prefix).peek(object -> {
                    throw new UncheckedIOException("The stored files cannot be read", new IOException("Permission denied"));
                });
            }
        };
        StorageRoute.Migrating blocked = new StorageRoute.Migrating(StorageType.LOCAL, unreadable, StorageType.LOCAL, target);

        StorageTransfer failed = new StorageTransferJob(blocked, startedLongAgo(), transfers, cutoff -> false, CLOCK, () -> false,
            sleeps::add, this::settled).run().orElseThrow();

        assertThat(failed.state()).isEqualTo(StorageTransferState.FAILED);
        assertThat(failed.lastError()).startsWith("Listing the files failed: ");
    }

    @Test
    void aStoppedCopyReportsNothingAndCanResumeLater() throws InterruptedException {
        assertThat(run(startedLongAgo(), () -> true)).isEmpty();
        assertThat(target.exists(A)).isFalse();
    }

    @Test
    void progressOfACancelledTransferIsNotWrittenBack() throws InterruptedException {
        StorageTransfer transfer = startedLongAgo();
        transfers.save(transfer.finished(StorageTransferState.FAILED, NOW));
        int savesBefore = transfers.saves();

        run(transfer, () -> false);

        assertThat(transfers.latest()).hasValueSatisfying(row -> assertThat(row.state()).isEqualTo(StorageTransferState.FAILED));
        assertThat(transfers.saves()).isEqualTo(savesBefore);
    }

    @Test
    void aMoveThatCannotSettleIsRecordedAsFailedSoItCanBeRetried() throws InterruptedException {
        StorageTransfer failed = new StorageTransferJob(route(), startedLongAgo(), transfers, cutoff -> false, CLOCK, () -> false,
            sleeps::add, done -> {
                throw new IllegalStateException("settings could not be saved");
            }).run().orElseThrow();

        assertThat(failed.state()).isEqualTo(StorageTransferState.FAILED);
        assertThat(failed.lastError()).contains("settings could not be saved");
        assertThat(transfers.latest()).hasValueSatisfying(row -> assertThat(row.state()).isEqualTo(StorageTransferState.FAILED));
    }

    private StorageTransfer startedLongAgo() {
        StorageTransfer transfer = StorageTransfer.started("t-1", StorageType.LOCAL, StorageType.LOCAL, NOW.minus(Duration.ofHours(1)));
        transfers.insert(transfer);
        return transfer;
    }

    private Optional<StorageTransfer> run(StorageTransfer transfer, BooleanSupplier stopped)
        throws InterruptedException {
        return new StorageTransferJob(route(), transfer, transfers, cutoff -> false, CLOCK, stopped, sleeps::add, this::settled).run();
    }

    private Optional<StorageTransfer> runTo(ObjectStorage failingTarget) throws InterruptedException {
        StorageRoute.Migrating failing = new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.LOCAL, failingTarget);
        return new StorageTransferJob(failing, startedLongAgo(), transfers, cutoff -> false, CLOCK, () -> false, sleeps::add,
            this::settled).run();
    }

    private StorageTransfer settled(StorageTransfer done) {
        transfers.saveWhileRunning(done);
        return done;
    }

    private StorageRoute.Migrating route() {
        return new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.LOCAL, target);
    }

    private static final class AdvancingClock extends Clock {
        private Instant now;

        private AdvancingClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
