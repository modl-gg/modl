package gg.modl.backend.backup;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RestoredDatabaseMarkerTest {
    private static final Instant RESTORED = Instant.parse("2026-01-01T12:30:15.250Z");

    @TempDir
    Path dataRoot;

    private Path file;
    private RestoredDatabaseMarker marker;

    @BeforeEach
    void setUp() {
        file = dataRoot.resolve(RestoredDatabaseMarker.FILE_NAME);
        marker = new RestoredDatabaseMarker(dataRoot);
    }

    @Test
    void nothingIsProtectedWithoutARestore() {
        assertThat(marker.protectedBefore(RESTORED)).isEqualTo(Instant.EPOCH);
    }

    @Test
    void theTimeBeforeARestoreIsProtectedForFourteenDays() throws Exception {
        marker.begin(RESTORED);

        assertThat(marker.protectedBefore(RESTORED)).isEqualTo(RESTORED);
        assertThat(marker.protectedBefore(RESTORED.plus(RestoredDatabaseMarker.PROTECTION).minusMillis(1))).isEqualTo(RESTORED);
        assertThat(file).exists();

        assertThat(marker.protectedBefore(RESTORED.plus(RestoredDatabaseMarker.PROTECTION))).isEqualTo(Instant.EPOCH);
        assertThat(file).doesNotExist();
    }

    @Test
    void aFileThatCannotBeReadCountsFromItsOwnTime() throws Exception {
        Files.writeString(file, "yesterday");
        Files.setLastModifiedTime(file, FileTime.from(Instant.parse("2026-01-01T12:00:00Z")));

        assertThat(marker.protectedBefore(RESTORED)).isEqualTo(Instant.parse("2026-01-01T12:00:00Z"));
    }

    @Test
    void aFullRestoreEndsTheProtection() throws Exception {
        marker.begin(RESTORED);

        marker.clear();

        assertThat(marker.protectedBefore(RESTORED)).isEqualTo(Instant.EPOCH);
    }
}
