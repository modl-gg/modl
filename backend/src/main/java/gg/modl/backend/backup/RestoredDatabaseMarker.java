package gg.modl.backend.backup;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;

public final class RestoredDatabaseMarker {
    public static final Duration PROTECTION = Duration.ofDays(14);
    static final String FILE_NAME = "restored-database.txt";

    private final Path file;

    public RestoredDatabaseMarker(Path dataRoot) {
        this.file = dataRoot.resolve(FILE_NAME);
    }

    public void begin(Instant restoredAt) throws IOException {
        BackupFiles.writeAtomically(file, output -> output.write(restoredAt.toString().getBytes(StandardCharsets.UTF_8)));
    }

    public void clear() throws IOException {
        Files.deleteIfExists(file);
    }

    public Instant protectedBefore(Instant now) {
        if (!Files.exists(file)) {
            return Instant.EPOCH;
        }
        try {
            Instant restoredAt = restoredAt();
            if (now.isBefore(restoredAt.plus(PROTECTION))) {
                return restoredAt;
            }
            clear();
            return Instant.EPOCH;
        } catch (IOException e) {
            throw new UncheckedIOException("The time of the last database restore cannot be read from " + file, e);
        }
    }

    private Instant restoredAt() throws IOException {
        try {
            return Instant.parse(Files.readString(file, StandardCharsets.UTF_8).strip());
        } catch (IOException | DateTimeException e) {
            return Files.getLastModifiedTime(file).toInstant();
        }
    }
}
