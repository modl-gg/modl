package gg.modl.backend.backup;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UploadsRestoreMarkerTest {
    private static final Path BACKUP = Path.of("/exports/backup.zip");
    private static final Path FIRST = Path.of("/data/backups/pre-restore-20260601-120000.zip");
    private static final Path SECOND = Path.of("/data/backups/pre-restore-20260602-120000.zip");

    @TempDir
    Path dataRoot;

    @Test
    void theFirstSafetyBackupStaysRecordedWhileTheRestoreIsRepeated() throws IOException {
        UploadsRestoreMarker marker = new UploadsRestoreMarker(dataRoot);
        assertThat(marker.safetyBackup()).isEmpty();

        marker.begin(BACKUP, Optional.of(FIRST));
        marker.begin(BACKUP, Optional.of(SECOND));

        assertThat(marker.safetyBackup()).contains(FIRST);
        assertThat(marker.warning()).hasValueSatisfying(warning ->
            assertThat(warning).contains("A restore of " + BACKUP + " stopped").doesNotContain(FIRST.toString()));

        marker.clear();
        assertThat(marker.safetyBackup()).isEmpty();
        assertThat(marker.warning()).isEmpty();
    }

    @Test
    void aMarkerOfAnEarlierVersionNamesNoSafetyBackup() throws IOException {
        Files.writeString(dataRoot.resolve(UploadsRestoreMarker.FILE_NAME), BACKUP.toString());
        UploadsRestoreMarker marker = new UploadsRestoreMarker(dataRoot);

        assertThat(marker.safetyBackup()).isEmpty();
        assertThat(marker.warning()).hasValueSatisfying(warning -> assertThat(warning).contains(BACKUP.toString()));

        marker.begin(BACKUP, Optional.of(SECOND));
        assertThat(marker.safetyBackup()).contains(SECOND);
    }
}
