package gg.modl.backend.status.facts;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.infrastructure.disk.DiskSpaceFloor;
import gg.modl.backend.status.StatusFact;
import gg.modl.backend.status.StatusLevel;
import gg.modl.backend.storage.StorageProperties;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.backend.StorageBackendView;
import gg.modl.backend.storage.backend.StorageTransfer;
import gg.modl.backend.storage.backend.StorageTransferState;
import java.io.IOException;
import java.nio.file.FileStore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.nio.file.attribute.FileAttributeView;
import java.nio.file.attribute.FileStoreAttributeView;
import org.junit.jupiter.api.Test;

class StorageStatusFactsTest {
    private static final long GIB = 1024L * 1024 * 1024;

    @Test
    void theDiskFactFollowsTheFloorThatRefusesWrites() throws IOException {
        long floor = DiskSpaceFloor.DEFAULT.minimumFreeBytes();

        assertThat(StorageStatusFacts.diskFree(new FixedStore(10 * GIB, floor - 1)).level()).isEqualTo(StatusLevel.PROBLEM);
        assertThat(StorageStatusFacts.diskFree(new FixedStore(10 * GIB, floor + GIB / 2)).level()).isEqualTo(StatusLevel.WARNING);
        assertThat(StorageStatusFacts.diskFree(new FixedStore(10 * GIB, 3 * floor)).level()).isEqualTo(StatusLevel.OK);
    }

    @Test
    void aLargeDiskUsesTheProportionalFloor() throws IOException {
        long total = 1000 * GIB;

        assertThat(StorageStatusFacts.diskFree(new FixedStore(total, 30 * GIB)).level()).isEqualTo(StatusLevel.PROBLEM);
    }

    @Test
    void storageThisInstallationCannotClaimIsAProblem() {
        StorageBackendView configured = new StorageBackendView(StorageType.S3, true, StorageProperties.S3.EMPTY, Optional.empty(),
            Optional.empty(), List.of(), false);

        StatusFact refused = StorageStatusFacts.backend(configured, true);

        assertThat(refused.level()).isEqualTo(StatusLevel.PROBLEM);
        assertThat(refused.value()).startsWith("S3 (set by configuration), ");
        assertThat(StorageStatusFacts.backend(configured, false).level()).isEqualTo(StatusLevel.OK);
    }

    @Test
    void aRunningTransferNamesTheTargetLikeTheBackendLine() {
        StorageTransfer toLocal = new StorageTransfer("transfer", StorageType.S3, StorageType.LOCAL, StorageTransferState.RUNNING,
            new StorageTransfer.TransferCounts(2, 10, 1, 0), null, Instant.EPOCH, Instant.EPOCH, null);
        StorageTransfer toS3 = new StorageTransfer("transfer", StorageType.LOCAL, StorageType.S3, StorageTransferState.RUNNING,
            StorageTransfer.TransferCounts.NONE, null, Instant.EPOCH, Instant.EPOCH, null);

        StatusFact local = StorageStatusFacts.latestTransfer(toLocal);

        assertThat(local.level()).isEqualTo(StatusLevel.WARNING);
        assertThat(local.value()).isEqualTo("moving to the data directory: 2 copied, 1 already there, 0 failed");
        assertThat(StorageStatusFacts.latestTransfer(toS3).value()).startsWith("moving to S3: ");
    }

    private static final class FixedStore extends FileStore {
        private final long total;
        private final long usable;

        private FixedStore(long total, long usable) {
            this.total = total;
            this.usable = usable;
        }

        @Override
        public String name() {
            return "fixed";
        }

        @Override
        public String type() {
            return "fixed";
        }

        @Override
        public boolean isReadOnly() {
            return false;
        }

        @Override
        public long getTotalSpace() {
            return total;
        }

        @Override
        public long getUsableSpace() {
            return usable;
        }

        @Override
        public long getUnallocatedSpace() {
            return usable;
        }

        @Override
        public boolean supportsFileAttributeView(Class<? extends FileAttributeView> type) {
            return false;
        }

        @Override
        public boolean supportsFileAttributeView(String name) {
            return false;
        }

        @Override
        public <V extends FileStoreAttributeView> V getFileStoreAttributeView(Class<V> type) {
            return null;
        }

        @Override
        public Object getAttribute(String attribute) {
            return null;
        }
    }
}
