package gg.modl.backend.infrastructure.disk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StaleUploadPartsTest {
    private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");

    @TempDir
    Path directory;

    @Test
    void onlyPartsOlderThanAnHourAreDeleted() throws IOException {
        Path stale = part("stale.tmp", Duration.ofMinutes(61));
        Path fresh = part("fresh.tmp", Duration.ofMinutes(59));
        Path folder = Files.createDirectory(directory.resolve("folder"));

        parts(directory).deleteLeftovers();

        assertThat(stale).doesNotExist();
        assertThat(fresh).exists();
        assertThat(folder).exists();
    }

    @Test
    void aFolderThatWasNeverCreatedIsNoProblem() {
        assertThatCode(() -> parts(directory.resolve("missing")).deleteLeftovers()).doesNotThrowAnyException();
    }

    private static StaleUploadParts parts(Path directory) {
        return new StaleUploadParts(directory, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Path part(String name, Duration age) throws IOException {
        Path part = Files.writeString(directory.resolve(name), "part");
        Files.setLastModifiedTime(part, FileTime.from(NOW.minus(age)));
        return part;
    }
}
