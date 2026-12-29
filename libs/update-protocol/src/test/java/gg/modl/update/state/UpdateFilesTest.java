package gg.modl.update.state;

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
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.function.Executable;
import gg.modl.update.TestReleases;
import gg.modl.update.host.CopyLockProbe;
import gg.modl.update.host.HostLocks;
import gg.modl.update.json.FailureText;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.version.ReleaseVersion;

class UpdateFilesTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    @TempDir
    Path dataDirectory;

    @Test
    void onlyAFileThatStopsTheStartIsNamedAsTheWayToStartAgain() throws IOException {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        Files.createDirectories(files.pendingFile().getParent());
        for (Path file : Arrays.asList(files.pendingFile(), files.committedFile(), files.lastFailureFile(), files.pluginUpdateFile())) {
            Files.write(file, "{".getBytes(StandardCharsets.UTF_8));
        }

        assertTrue(messageOf(files::readPending).endsWith("Move it away or restore it to start modl."));
        assertTrue(messageOf(files::readCommitted).endsWith("Move it away or restore it to start modl."));
        assertFalse(messageOf(files::readLastFailure).contains("start modl"));
        assertFalse(messageOf(new PluginUpdateFiles(files)::read).contains("start modl"));
    }

    private static String messageOf(Executable read) {
        return String.valueOf(assertThrows(UpdateStateException.class, read).getMessage());
    }

    @Test
    void writesAndReadsStateAtomically() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        UpdateTransaction pending = UpdateTransaction.builder("id-1", TransactionKind.JAR, ReleaseVersion.parse("3.0.0"),
                ReleaseVersion.parse("3.0.1"), NOW)
            .toArtifact(files.relativeArtifact(ReleaseVersion.parse("3.0.1"), ArtifactKind.SERVER)).build()
            .migrating(true, "pre-update-20261201-120000.zip", "d".repeat(64));

        files.writePending(pending);
        UpdateTransaction read = files.readPending();

        assertEquals("id-1", read.id());
        assertEquals(ReleaseVersion.parse("3.0.1"), read.to());
        assertEquals("versions/3.0.1/modl-server-3.0.1.jar", read.toArtifact());
        assertEquals(true, read.schemaChanges());
        assertEquals(pending, read);
        assertFalse(hasTemporaryFiles(files.root()));
        if (Files.getFileStore(files.pendingFile()).supportsFileAttributeView("posix")) {
            assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                Files.getPosixFilePermissions(files.pendingFile()));
        }
    }

    @Test
    void missingFilesReadAsAbsent() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);

        assertNull(files.readPending());
        assertNull(files.readCommitted());
        assertNull(files.readLastFailure());
        assertFalse(files.hasState());
    }

    @Test
    void corruptFilesFailClosedAndNameTheFile() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        Files.createDirectories(files.root());
        Files.write(files.pendingFile(), "{not json".getBytes(StandardCharsets.UTF_8));

        UpdateStateException failure = assertThrows(UpdateStateException.class, files::readPending);
        assertTrue(failure.getMessage().contains(files.pendingFile().toString()));

        Files.write(files.committedFile(), new byte[UpdateFiles.MAX_STATE_BYTES + 1]);
        assertThrows(UpdateStateException.class, files::readCommitted);
    }

    @Test
    void artifactPathsCannotEscapeTheVersionsFolder() {
        UpdateFiles files = new UpdateFiles(dataDirectory);

        assertThrows(UpdateStateException.class, () -> files.resolve("../../etc/passwd"));
        assertThrows(UpdateStateException.class, () -> files.resolve("versions/../pending.json"));
        assertThrows(UpdateStateException.class, () -> files.versionOf("versions/not-a-version/modl.jar"));
    }

    @Test
    void theRecordedArtifactIsTheFileTheDownloadWrites() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        ReleaseVersion version = ReleaseVersion.parse("3.0.1");

        for (ArtifactKind kind : ArtifactKind.values()) {
            String recorded = files.relativeArtifact(version, kind);

            assertEquals("versions/3.0.1/" + kind.fileName(version), recorded);
            assertEquals(files.artifactPath(version, kind), files.resolve(recorded));
        }
    }

    @Test
    void aStrandedUpdateIsRecordedOncePerTransaction() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        UpdateTransaction first = UpdateTransaction.builder("first", TransactionKind.JAR, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build().migrating(true).failed("did not start");
        UpdateTransaction second = UpdateTransaction.builder("second", TransactionKind.JAR, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW.minusSeconds(60)).build().migrating(true).failed("did not start");

        files.recordStranded(first, NOW);
        files.recordStranded(first, NOW.plusSeconds(60));
        assertEquals("first", files.readLastFailure().transaction());
        assertEquals(NOW, files.readLastFailure().failedAt());

        files.recordStranded(second, NOW.plusSeconds(120));
        assertEquals("second", files.readLastFailure().transaction());
        assertEquals(NOW.plusSeconds(120), files.readLastFailure().failedAt());
    }

    @Test
    void committedTransactionWinsWhenReadingState() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        UpdateTransaction pending = UpdateTransaction.builder("id-2", TransactionKind.JAR, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build().starting();
        files.writePending(pending);
        files.writeCommitted(CommittedUpdate.of(pending, NOW));

        UpdateState state = files.readState();

        assertNull(state.pending());
        assertTrue(state.pendingAlreadyCommitted());
        assertEquals("id-2", state.committed().transactionId());
    }

    @Test
    void deletesOtherVersionFolders() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        ReleaseVersion kept = ReleaseVersion.parse("3.0.2");
        Files.createDirectories(files.versionDirectory(ReleaseVersion.parse("3.0.1")));
        Files.createDirectories(files.versionDirectory(kept));

        files.deleteVersionsExcept(Set.of(kept));

        assertFalse(Files.exists(files.versionDirectory(ReleaseVersion.parse("3.0.1"))));
        assertTrue(Files.exists(files.versionDirectory(kept)));
    }

    @Test
    void fieldsKindsAndPhasesOfALaterVersionSurviveARewrite() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        files.writePending(UpdateTransaction.builder("u-later", TransactionKind.JAR, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build());
        Path pendingFile = files.pendingFile();
        String written = new String(Files.readAllBytes(pendingFile), StandardCharsets.UTF_8);
        String later = written.replace("\"kind\":\"JAR\"", "\"kind\":\"SIDECAR\"")
            .replace("\"phase\":\"STAGED\"", "\"phase\":\"WARMING\"")
            .replaceFirst("\\{", "{\"ratio\":0.5,\"scaled\":1e3,\"huge\":12345678901234567890,"
                + "\"nested\":{\"list\":[1,-2.25,true,null,\"x\"]},");
        Files.write(pendingFile, later.getBytes(StandardCharsets.UTF_8));

        UpdateTransaction read = files.readPending();
        assertEquals(TransactionKind.OTHER, read.kind());
        assertEquals(UpdatePhase.UNKNOWN, read.phase());
        assertTrue(read.databaseMayHaveChanged());
        files.updatePending("u-later", UpdateTransaction::rollingBack);

        String rewritten = new String(Files.readAllBytes(pendingFile), StandardCharsets.UTF_8);
        for (String kept : new String[] {"\"kind\":\"SIDECAR\"", "\"phase\":\"WARMING\"", "\"ratio\":0.5", "\"scaled\":1e3",
            "\"huge\":12345678901234567890", "\"list\":[1,-2.25,true,null,\"x\"]", "\"direction\":\"ROLLBACK\""}) {
            assertTrue(rewritten.contains(kept), kept + " in " + rewritten);
        }
    }

    @Test
    void aKnownCountThatIsNotAWholeNumberIsRefused() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        files.writePending(UpdateTransaction.builder("u-count", TransactionKind.JAR, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build());
        Path pendingFile = files.pendingFile();
        String written = new String(Files.readAllBytes(pendingFile), StandardCharsets.UTF_8);
        Files.write(pendingFile, written.replace("\"attempts\":0", "\"attempts\":0.5").getBytes(StandardCharsets.UTF_8));

        assertThrows(IOException.class, files::readPending);
    }

    @Test
    void keepsAVersionFolderThisProcessIsStillPreparing() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        Path preparing = Files.createDirectories(files.versionDirectory(ReleaseVersion.parse("3.0.3")));
        HostLocks.markHeld(preparing);
        try {
            files.deleteVersionsExcept(Set.of(ReleaseVersion.parse("3.0.2")));

            assertTrue(Files.exists(preparing));
        } finally {
            HostLocks.releaseHeld(preparing);
        }
        files.deleteVersionsExcept(Set.of(ReleaseVersion.parse("3.0.2")));

        assertFalse(Files.exists(preparing));
    }

    @Test
    void theVersionsInUseAreTheBaseTheCommittedReleaseAndBothEndsOfThePendingUpdate() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        ReleaseVersion base = ReleaseVersion.parse("3.0.0");
        ReleaseVersion committed = ReleaseVersion.parse("3.0.1");
        ReleaseVersion next = ReleaseVersion.parse("3.0.2");

        assertEquals(Set.of(base), files.readState().versionsInUse(base));

        UpdateTransaction update = UpdateTransaction.builder("u-1", TransactionKind.JAR, base, committed, NOW).build().backingUp()
            .migrating(false).starting();
        files.writeCommitted(CommittedUpdate.of(update, NOW));
        files.writePending(UpdateTransaction.builder("u-2", TransactionKind.JAR, committed, next, NOW).build());

        assertEquals(Set.of(base, committed, next), files.readState().versionsInUse(base));
    }

    @Test
    void keepsDeletingAfterAFolderFails() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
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
        UpdateFiles files = new UpdateFiles(dataDirectory);
        String huge = "x".repeat(100_000);
        UpdateTransaction staged = UpdateTransaction.builder("id-3", TransactionKind.EMBEDDED, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build().failed(huge);

        files.writePending(staged);
        assertEquals(FailureText.MAX_LENGTH, files.readState().pending().failure().length());

        files.writePending(UpdateTransaction.builder("id-3", TransactionKind.EMBEDDED, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build().timedOut(NOW, huge));
        assertEquals(FailureText.MAX_LENGTH, files.readState().pending().failure().length());

        files.writeLastFailure(FailedUpdate.of(staged, NOW, false));
        assertEquals(FailureText.MAX_LENGTH, files.readLastFailure().reason().length());
    }

    @Test
    void aStaleWriteOfTheSameAttemptKeepsItsTimeout() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        UpdateTransaction inMemory = UpdateTransaction.builder("id-4", TransactionKind.EMBEDDED, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build().nextAttempt().migrating(false);
        files.writePending(inMemory);

        files.updatePending("id-4", pending -> pending.timedOut(NOW, "no progress"));
        UpdateTransaction written = files.replacePending(inMemory.starting());

        UpdateTransaction read = files.readPending();
        assertEquals(UpdatePhase.STARTING, read.phase());
        assertTrue(read.exhausted());
        assertEquals("no progress", read.failure());
        assertEquals(read.attempts(), written.attempts());
    }

    @Test
    void onlyAStartThatIsStillGoingForwardIsCommitted() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        UpdateTransaction starting = UpdateTransaction.builder("held", TransactionKind.MANUAL, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build().migrating(false).starting();

        files.writePending(starting.rollingBack());
        assertFalse(files.commitPending(starting, NOW));
        assertNull(files.readCommitted());
        assertEquals(UpdateDirection.ROLLBACK, files.readPending().direction());

        files.writePending(starting);
        assertTrue(files.commitPending(starting, NOW));
        assertEquals("held", files.readCommitted().transactionId());
        assertNull(files.readPending());
    }

    @Test
    void aChangeForAnotherAttemptWritesNothing() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        UpdateTransaction pending = UpdateTransaction.builder("id-5", TransactionKind.EMBEDDED, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build();
        files.writePending(pending);

        assertNull(files.updatePending("another", current -> current.timedOut(NOW, "stalled")));
        assertNull(files.readPending().failure());
    }

    @Test
    void concurrentWritersNeverDamageTheStateFile() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        UpdateTransaction pending = UpdateTransaction.builder("id-6", TransactionKind.EMBEDDED, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build();
        files.writePending(pending);
        ExecutorService writers = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> runs = new ArrayList<>();
            runs.add(writers.submit(() -> {
                for (int i = 0; i < 200; i++) {
                    files.replacePending(pending.starting());
                }
                return null;
            }));
            runs.add(writers.submit(() -> {
                for (int i = 0; i < 200; i++) {
                    files.updatePending("id-6", current -> current.timedOut(NOW, "stalled " + current.attempts()));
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
        assertTrue(read.exhausted());
        assertFalse(hasTemporaryFiles(files.root()));
    }

    @Test
    void aWriteRemovesTheTemporaryFilesAnInterruptedWriteLeftBehind() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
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

    @Test
    void readsAPendingFileWrittenByANewerModlConservatively() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        Files.createDirectories(files.root());
        Files.write(files.pendingFile(), ("{\"format\":2,\"id\":\"id-8\",\"kind\":\"FABRIC\",\"from\":\"3.0.0\",\"to\":\"3.0.1\","
            + "\"direction\":\"FORWARD\",\"phase\":\"VERIFYING_PAYLOAD\",\"attempts\":1,\"createdAt\":\"2026-12-01T12:00:00Z\","
            + "\"addedLater\":{\"any\":[1,2]}}").getBytes(StandardCharsets.UTF_8));

        UpdateTransaction read = files.readPending();

        assertEquals(TransactionKind.OTHER, read.kind());
        assertEquals(UpdatePhase.UNKNOWN, read.phase());
        assertTrue(read.databaseMayHaveChanged());
        assertFalse(read.rollbackAllowed());

        files.writePending(read.timedOut(NOW, "stalled").rollingBack());
        String rewritten = new String(Files.readAllBytes(files.pendingFile()), StandardCharsets.UTF_8);
        assertTrue(rewritten.contains("\"kind\":\"FABRIC\""), rewritten);
        assertTrue(rewritten.contains("\"phase\":\"VERIFYING_PAYLOAD\""), rewritten);
        assertTrue(rewritten.contains("\"direction\":\"ROLLBACK\""), rewritten);
        assertTrue(rewritten.contains("\"addedLater\":{\"any\":[1,2]}"), rewritten);
    }

    @Test
    void refusesAPendingFileOfANewerFormatByName() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        Files.createDirectories(files.root());
        Files.write(files.pendingFile(), "{\"format\":3}".getBytes(StandardCharsets.UTF_8));

        UpdateStateException failure = assertThrows(UpdateStateException.class, files::readPending);
        assertTrue(failure.getMessage().contains("newer modl"), failure.getMessage());
    }

    @Test
    void refusesAnUnknownDirection() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        Files.createDirectories(files.root());
        Files.write(files.pendingFile(), ("{\"format\":2,\"id\":\"id-9\",\"kind\":\"JAR\",\"from\":\"3.0.0\",\"to\":\"3.0.1\","
            + "\"direction\":\"SIDEWAYS\",\"phase\":\"STAGED\",\"attempts\":0,\"createdAt\":\"2026-12-01T12:00:00Z\"}")
            .getBytes(StandardCharsets.UTF_8));

        assertThrows(UpdateStateException.class, files::readPending);
    }

    @Test
    void recordsRevokedKeysAndNeverForgetsThem() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        TestReleases kept = TestReleases.create();
        TestReleases revoked = TestReleases.create();
        ReleaseKeys bundled = TestReleases.keys(revoked, kept);
        ReleaseTrust trust = ReleaseTrust.of(bundled, files);

        trust.verify(kept.envelope(TestReleases.manifest("3.0.1").revokeKey(revoked.keyId())));
        trust.verify(kept.envelope(TestReleases.manifest("3.0.2")));

        assertEquals(Set.of(revoked.keyId()), files.readRevokedKeys().keys());
        assertEquals(Set.of(kept.keyId()), trust.keys().keyIds());
        assertThrows(ReleaseVerificationException.class, () -> trust.verify(revoked.envelope(TestReleases.manifest("3.0.3"))));
    }

    @Test
    void anotherProcessCannotTakeTheStateLockDuringAnUpdate() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        UpdateTransaction pending = UpdateTransaction.builder("id-10", TransactionKind.JAR, ReleaseVersion.parse("3.0.0"),
            ReleaseVersion.parse("3.0.1"), NOW).build();
        files.writePending(pending);

        Path stateLock = files.root().resolve(UpdateFiles.STATE_LOCK);
        List<String> duringTheUpdate = new ArrayList<>();
        UpdateTransaction updated = files.updatePending("id-10", current -> {
            duringTheUpdate.add(probe(stateLock));
            return current.starting();
        });

        assertEquals(List.of(CopyLockProbe.HELD), duringTheUpdate);
        assertEquals(CopyLockProbe.FREE, probe(stateLock));
        assertEquals(pending.starting(), updated);
    }

    private static String probe(Path lock) {
        try {
            return CopyLockProbe.fromAnotherProcess(lock);
        } catch (Exception e) {
            throw new AssertionError("The lock could not be probed", e);
        }
    }

    private static boolean hasTemporaryFiles(Path directory) throws IOException {
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.anyMatch(entry -> entry.getFileName().toString().endsWith(".tmp"));
        }
    }
}
