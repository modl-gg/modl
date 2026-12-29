package gg.modl.update.state;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.update.host.CopyLockProbe;
import gg.modl.update.release.ArtifactFiles;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.ArtifactMismatchException;
import gg.modl.update.release.Hex;
import gg.modl.update.release.ReleaseArtifact;
import gg.modl.update.version.ReleaseVersion;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class VerifiedCopyTest {
    private static final ReleaseVersion VERSION = ReleaseVersion.parse("3.0.1");
    private static final byte[] RELEASED = "the signed server bytes".getBytes(StandardCharsets.UTF_8);
    private static final byte[] TAMPERED = "attacker controlled bytes".getBytes(StandardCharsets.UTF_8);
    private static final long PROBE_SECONDS = 30;

    @TempDir
    Path temp;

    @Test
    void theCopyKeepsTheVerifiedBytesWhenTheSourceIsReplacedAfterTheHash() throws IOException {
        Path source = released();

        try (VerifiedCopy copy = VerifiedCopy.of(source, artifact(), runDirectory())) {
            Files.write(source, TAMPERED);

            assertArrayEquals(RELEASED, Files.readAllBytes(copy.file()));
            assertFalse(copy.file().equals(source));
        }
    }

    @Test
    void aSourceThatNoLongerMatchesIsNeverCopied() throws IOException {
        Path source = released();
        Files.write(source, TAMPERED);

        assertThrows(ArtifactMismatchException.class, () -> VerifiedCopy.of(source, artifact(), runDirectory()));
        assertTrue(isEmpty(runDirectory()));
    }

    @Test
    void aLargerSourceStopsAtTheListedSize() throws IOException {
        Path source = released();
        Files.write(source, (new String(RELEASED, StandardCharsets.UTF_8) + "!").getBytes(StandardCharsets.UTF_8));

        assertThrows(ArtifactMismatchException.class, () -> VerifiedCopy.of(source, artifact(), runDirectory()));
    }

    @Test
    void closingRemovesTheCopy() throws IOException {
        VerifiedCopy copy = VerifiedCopy.of(released(), artifact(), runDirectory());

        copy.close();

        assertFalse(Files.exists(copy.file()));
    }

    @Test
    void aCopyInUseSurvivesTheCleanupOfAnotherOneAndAnAbandonedCopyDoesNot() throws IOException {
        Path abandoned = Files.createDirectories(runDirectory().resolve("abandoned"));
        Files.write(abandoned.resolve(VerifiedCopy.LOCK_FILE), new byte[0]);
        pastTheGrace(abandoned);
        Path source = released();

        try (VerifiedCopy first = VerifiedCopy.of(source, artifact(), runDirectory())) {
            pastTheGrace(first.file().getParent());
            try (VerifiedCopy second = VerifiedCopy.of(source, artifact(), runDirectory())) {
                assertTrue(Files.exists(first.file()));
                assertTrue(Files.exists(second.file()));
                assertFalse(Files.exists(abandoned));
            }
        }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aCleanupInTheSameProcessKeepsTheLockOfACopyInUse() throws Exception {
        Path source = released();

        try (VerifiedCopy first = VerifiedCopy.of(source, artifact(), runDirectory())) {
            Path held = first.file().getParent();
            pastTheGrace(held);
            try (VerifiedCopy second = VerifiedCopy.of(source, artifact(), runDirectory())) {
                assertTrue(Files.exists(first.file()));
                assertTrue(Files.exists(second.file()));
                assertEquals(CopyLockProbe.HELD, probeFromAnotherProcess(held.resolve(VerifiedCopy.LOCK_FILE)));
            }
        }
    }

    @Test
    void aCopyBeingCreatedSurvivesTheCleanupOfAnotherProcess() throws IOException {
        Path withoutLock = Files.createDirectories(runDirectory().resolve("without-lock"));
        Path unlocked = Files.createDirectories(runDirectory().resolve("unlocked"));
        Files.write(unlocked.resolve(VerifiedCopy.LOCK_FILE), new byte[0]);

        VerifiedCopy.removeAbandoned(runDirectory());

        assertTrue(Files.exists(withoutLock));
        assertTrue(Files.exists(unlocked));
    }

    @Test
    void unlockedCopiesPastTheGraceAreRemoved() throws IOException {
        Path withoutLock = Files.createDirectories(runDirectory().resolve("without-lock"));
        Path unlocked = Files.createDirectories(runDirectory().resolve("unlocked"));
        Files.write(unlocked.resolve(VerifiedCopy.LOCK_FILE), new byte[0]);
        pastTheGrace(withoutLock);
        pastTheGrace(unlocked);

        VerifiedCopy.removeAbandoned(runDirectory());

        assertFalse(Files.exists(withoutLock));
        assertFalse(Files.exists(unlocked));
    }

    private static String probeFromAnotherProcess(Path lockFile) throws Exception {
        Path java = Paths.get(System.getProperty("java.home"), "bin", "java");
        Path classes = Paths.get(CopyLockProbe.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Process probe = new ProcessBuilder(java.toString(), "-cp", classes.toString(), CopyLockProbe.class.getName(),
            lockFile.toString()).redirectErrorStream(true).start();
        try (BufferedReader output = new BufferedReader(new InputStreamReader(probe.getInputStream(), StandardCharsets.UTF_8))) {
            String answer = output.readLine();
            assertTrue(probe.waitFor(PROBE_SECONDS, TimeUnit.SECONDS));
            return answer;
        } finally {
            probe.destroyForcibly();
        }
    }

    private static void pastTheGrace(Path copy) throws IOException {
        Files.setLastModifiedTime(copy,
            FileTime.fromMillis(System.currentTimeMillis() - VerifiedCopy.ABANDONED_AFTER_MILLIS - TimeUnit.MINUTES.toMillis(1)));
    }

    private Path released() throws IOException {
        Path directory = Files.createDirectories(temp.resolve("versions").resolve(VERSION.toString()));
        return Files.write(directory.resolve(ArtifactKind.SERVER.fileName(VERSION)), RELEASED);
    }

    private Path runDirectory() {
        return temp.resolve("run");
    }

    private static ReleaseArtifact artifact() {
        return ReleaseArtifact.pinned(ArtifactKind.SERVER, VERSION, sha256(RELEASED), RELEASED.length);
    }

    private static String sha256(byte[] content) {
        return Hex.encode(ArtifactFiles.newDigest().digest(content));
    }

    private static boolean isEmpty(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return true;
        }
        try (Stream<Path> entries = Files.list(directory)) {
            return !entries.findAny().isPresent();
        }
    }
}
