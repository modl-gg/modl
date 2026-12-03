package gg.modl.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpdateFilesTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    @TempDir
    Path dataDirectory;

    @Test
    void writesAndReadsStateAtomically() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory, new GsonJson());
        UpdateTransaction pending = UpdateTransaction.builder("id-1", TransactionKind.JAR, ReleaseVersion.parse("3.0.0"),
                ReleaseVersion.parse("3.0.1"), NOW)
            .managed(true).toArtifact(files.relativeArtifact(ReleaseVersion.parse("3.0.1"), ArtifactKind.SERVER))
            .backup("pre-update-20261201-120000.zip", "d".repeat(64)).schemaChanged(true).build();

        files.writePending(pending);
        UpdateTransaction read = files.readPending();

        assertEquals("id-1", read.id());
        assertEquals(ReleaseVersion.parse("3.0.1"), read.to());
        assertEquals("versions/3.0.1/modl-server-3.0.1.jar", read.toArtifact());
        assertEquals(true, read.schemaChanged());
        assertFalse(hasTemporaryFiles(files.root()));
        if (Files.getFileStore(files.pendingFile()).supportsFileAttributeView("posix")) {
            assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                Files.getPosixFilePermissions(files.pendingFile()));
        }
    }

    @Test
    void missingFilesReadAsAbsent() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory, new GsonJson());

        assertNull(files.readPending());
        assertNull(files.readCommitted());
        assertNull(files.readLastFailure());
        assertFalse(files.hasState());
    }

    @Test
    void corruptFilesFailClosedAndNameTheFile() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory, new GsonJson());
        Files.createDirectories(files.root());
        Files.write(files.pendingFile(), "{not json".getBytes(StandardCharsets.UTF_8));

        UpdateStateException failure = assertThrows(UpdateStateException.class, files::readPending);
        assertTrue(failure.getMessage().contains(files.pendingFile().toString()));

        Files.write(files.committedFile(), new byte[UpdateFiles.MAX_STATE_BYTES + 1]);
        assertThrows(UpdateStateException.class, files::readCommitted);
    }

    @Test
    void artifactPathsCannotEscapeTheVersionsFolder() {
        UpdateFiles files = new UpdateFiles(dataDirectory, new GsonJson());

        assertThrows(UpdateStateException.class, () -> files.resolve("../../etc/passwd"));
        assertThrows(UpdateStateException.class, () -> files.resolve("versions/../pending.json"));
        assertThrows(UpdateStateException.class, () -> files.versionOf("versions/not-a-version/modl.jar"));
    }

    @Test
    void committedTransactionWinsWhenReadingState() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory, new GsonJson());
        UpdateTransaction pending = UpdateTransaction.builder("id-2", TransactionKind.JAR, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).phase(UpdatePhase.STARTING).build();
        files.writePending(pending);
        files.writeCommitted(CommittedUpdate.of(pending, NOW));

        UpdateState state = files.readState();

        assertNull(state.pending());
        assertTrue(state.pendingAlreadyCommitted());
        assertEquals("id-2", state.committed().transactionId());
    }

    @Test
    void deletesOtherVersionFolders() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory, new GsonJson());
        ReleaseVersion kept = ReleaseVersion.parse("3.0.2");
        Files.createDirectories(files.versionDirectory(ReleaseVersion.parse("3.0.1")));
        Files.createDirectories(files.versionDirectory(kept));

        files.deleteVersionsExcept(Set.of(kept));

        assertFalse(Files.exists(files.versionDirectory(ReleaseVersion.parse("3.0.1"))));
        assertTrue(Files.exists(files.versionDirectory(kept)));
    }

    @Test
    void keepsDeletingAfterAFolderFails() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory, new GsonJson());
        assumeTrue(Files.getFileStore(dataDirectory).supportsFileAttributeView("posix"));
        Path undeletable = files.versionDirectory(ReleaseVersion.parse("3.0.1"));
        Path locked = Files.createDirectories(undeletable.resolve("locked"));
        Files.write(locked.resolve("modl-server-3.0.1.jar"), new byte[] {1});
        List<Path> stale = new ArrayList<>();
        for (String version : List.of("3.0.3", "3.0.4", "3.0.5", "3.0.6")) {
            stale.add(Files.createDirectories(files.versionDirectory(ReleaseVersion.parse(version))));
        }
        Set<PosixFilePermission> original = Files.getPosixFilePermissions(locked);
        Files.setPosixFilePermissions(locked, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_EXECUTE));
        try {
            assumeFalse(Files.isWritable(locked));

            List<Path> remaining = files.deleteVersionsExcept(Set.of(ReleaseVersion.parse("3.0.2")));

            assertEquals(List.of(undeletable), remaining);
            for (Path folder : stale) {
                assertFalse(Files.exists(folder));
            }
        } finally {
            Files.setPosixFilePermissions(locked, original);
        }
    }

    @Test
    void failureTextIsBoundedWhereverItIsSet() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory, new GsonJson());
        String huge = "x".repeat(100_000);
        UpdateTransaction staged = UpdateTransaction.builder("id-3", TransactionKind.EMBEDDED, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).failure(huge).build();

        files.writePending(staged);
        assertEquals(FailureText.MAX_LENGTH, files.readState().pending().failure().length());

        files.writePending(staged.toBuilder().failure(null).build().timedOut(huge));
        assertEquals(FailureText.MAX_LENGTH, files.readState().pending().failure().length());

        files.writeLastFailure(new FailedUpdate(staged.from(), staged.to(), NOW, huge, false));
        assertEquals(FailureText.MAX_LENGTH, files.readLastFailure().reason().length());
    }

    @Test
    void aStaleWriteOfTheSameAttemptKeepsItsTimeout() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory, new GsonJson());
        UpdateTransaction inMemory = UpdateTransaction.builder("id-4", TransactionKind.EMBEDDED, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).phase(UpdatePhase.MIGRATING).attempts(1).build();
        files.writePending(inMemory);

        files.updatePending("id-4", pending -> pending.timedOut("no progress"));
        UpdateTransaction written = files.replacePending(inMemory.inPhase(UpdatePhase.STARTING));

        UpdateTransaction read = files.readPending();
        assertEquals(UpdatePhase.STARTING, read.phase());
        assertTrue(read.exhaustedAttempts());
        assertEquals("no progress", read.failure());
        assertEquals(read.attempts(), written.attempts());
    }

    @Test
    void aChangeForAnotherAttemptWritesNothing() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory, new GsonJson());
        UpdateTransaction pending = UpdateTransaction.builder("id-5", TransactionKind.EMBEDDED, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build();
        files.writePending(pending);

        assertNull(files.updatePending("another", current -> current.timedOut("stalled")));
        assertNull(files.readPending().failure());
    }

    @Test
    void concurrentWritersNeverDamageTheStateFile() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory, new GsonJson());
        UpdateTransaction pending = UpdateTransaction.builder("id-6", TransactionKind.EMBEDDED, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build();
        files.writePending(pending);
        ExecutorService writers = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> runs = new ArrayList<>();
            runs.add(writers.submit(() -> {
                for (int i = 0; i < 200; i++) {
                    files.replacePending(pending.inPhase(UpdatePhase.STARTING));
                }
                return null;
            }));
            runs.add(writers.submit(() -> {
                for (int i = 0; i < 200; i++) {
                    files.updatePending("id-6", current -> current.timedOut("stalled " + current.attempts()));
                }
                return null;
            }));
            for (Future<?> run : runs) {
                run.get(60, TimeUnit.SECONDS);
            }
        } finally {
            writers.shutdownNow();
        }

        UpdateTransaction read = files.readPending();
        assertEquals("id-6", read.id());
        assertTrue(read.exhaustedAttempts());
        assertFalse(hasTemporaryFiles(files.root()));
    }

    @Test
    void aWriteRemovesTheTemporaryFilesAnInterruptedWriteLeftBehind() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory, new GsonJson());
        Files.createDirectories(files.root());
        Path interrupted = Files.write(files.root().resolve(UpdateFiles.PENDING + ".4711.tmp"), new byte[] {1});
        Files.setLastModifiedTime(interrupted, FileTime.from(Instant.now().minus(1, ChronoUnit.HOURS)));
        Path inFlight = Files.write(files.root().resolve(UpdateFiles.PENDING + ".4712.tmp"), new byte[] {1});
        Path otherTarget = Files.write(files.root().resolve(UpdateFiles.COMMITTED + ".4713.tmp"), new byte[] {1});
        Files.setLastModifiedTime(otherTarget, FileTime.from(Instant.now().minus(1, ChronoUnit.HOURS)));

        files.writePending(UpdateTransaction.builder("id-7", TransactionKind.JAR, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build());

        assertFalse(Files.exists(interrupted));
        assertTrue(Files.exists(inFlight));
        assertTrue(Files.exists(otherTarget));
        assertEquals("id-7", files.readPending().id());
    }

    private static boolean hasTemporaryFiles(Path directory) throws IOException {
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.anyMatch(entry -> entry.getFileName().toString().endsWith(".tmp"));
        }
    }
}
