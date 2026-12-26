package gg.modl.backend.backup;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BackupFilesTest {
    private static final Clock UTC_CLOCK = Clock.fixed(Instant.parse("2026-12-04T13:00:00Z"), ZoneOffset.UTC);
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    @TempDir
    Path directory;

    @Test
    void namesFollowTheNamingZoneAndNotTheZoneOfTheClock() {
        assertThat(new BackupFiles(directory, UTC_CLOCK, BERLIN).next("modl-backup-").getFileName())
            .hasToString("modl-backup-20261204-140000.zip");
        assertThat(new BackupFiles(directory, UTC_CLOCK.withZone(NEW_YORK), BERLIN).next("pre-restore-").getFileName())
            .hasToString("pre-restore-20261204-140000.zip");
    }

    @Test
    void namesInADifferentZoneShowThatZonesWallClock() {
        assertThat(new BackupFiles(directory, UTC_CLOCK, NEW_YORK).next("pre-update-").getFileName())
            .hasToString("pre-update-20261204-080000.zip");
    }

    @Test
    void theNewestTimeComesFromTheNameAndNotFromTheTimeOfTheFile() throws IOException {
        BackupFiles files = new BackupFiles(directory, UTC_CLOCK, BERLIN);
        Path newest = Files.writeString(directory.resolve("modl-backup-20261203-040000.zip"), "newest");
        Path copiedLater = Files.writeString(directory.resolve("modl-backup-20261201-040000.zip"), "older");
        Files.setLastModifiedTime(newest, FileTime.from(Instant.parse("2026-12-03T03:00:05Z")));
        Files.setLastModifiedTime(copiedLater, FileTime.from(Instant.parse("2026-12-04T10:00:00Z")));
        Files.writeString(directory.resolve("modl-backup-99999999-999999.zip"), "not a time");

        assertThat(files.newestTime("modl-backup-")).contains(Instant.parse("2026-12-03T03:00:00Z"));
        assertThat(files.newestTime("pre-update-")).isEmpty();
    }

    @Test
    void serverTimeNamesUseTheServerTimeZoneWhateverTheClockZone() {
        BackupFiles files = BackupFiles.inServerTime(directory, UTC_CLOCK);

        assertThat(files.zone()).isEqualTo(ZoneId.systemDefault());
        assertThat(files.next("modl-backup-").getFileName()).hasToString(
            new BackupFiles(directory, UTC_CLOCK, ZoneId.systemDefault()).next("modl-backup-").getFileName().toString());
    }
}
