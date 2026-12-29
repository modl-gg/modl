package gg.modl.minecraft.core.embedded;

import gg.modl.backend.embedded.EmbeddedServer;
import gg.modl.minecraft.core.connection.config.EmbeddedSettings;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.state.AttemptClock;
import gg.modl.update.state.CommittedUpdate;
import gg.modl.update.state.FailedUpdate;
import gg.modl.update.state.InstalledUpdateNotice;
import gg.modl.update.state.UpdateDirection;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdatePhase;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static gg.modl.minecraft.core.embedded.EmbeddedReleases.MINOR;
import static gg.modl.minecraft.core.embedded.EmbeddedReleases.NEXT_PATCH;
import static gg.modl.minecraft.core.embedded.EmbeddedReleases.PATCH;
import static gg.modl.minecraft.core.embedded.EmbeddedReleases.PLUGIN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddedStartPlanTest {
    private static final long START_SECONDS = 30;
    private static final Instant COMMITTED_AT = Instant.parse("2026-12-02T12:00:00Z");
    private static final PanelRestarts NO_RESTARTS = reason -> { };

    @TempDir
    Path temp;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private EmbeddedReleases releases;
    private EmbeddedBackendAssembly assembly;
    private ReleaseMirrorFixture mirror;

    @BeforeEach
    void dropInTheBasePayload() throws IOException {
        releases = new EmbeddedReleases(temp.resolve("work"), EmbeddedServerPaths.forPluginDataFolder(temp.resolve("modl")), logger);
        releases.dropInBase();
        mirror = ReleaseMirrorFixture.start();
        assembly = releases.assembly(EmbeddedSettings.builder().port(EmbeddedServerHostTest.freePort()).bindAddress("127.0.0.1").build(),
                Collections.singletonMap(ForwardedSwitches.BASE_URL, mirror.baseUrl()));
    }

    @AfterEach
    void clearFakeServerState() throws IOException {
        mirror.close();
        releases.close();
        System.clearProperty(EmbeddedServer.CLOSED_PROPERTY);
        System.clearProperty(EmbeddedServer.INTERNAL_KEY_PROPERTY);
        System.clearProperty(EmbeddedServer.STARTING_PROPERTY);
        System.clearProperty(EmbeddedServer.FAIL_UPDATE_PROPERTY);
    }

    @Test
    void withoutUpdateFilesThePinnedPayloadRuns() throws Exception {
        start().close();

        assertTrue(installed(EmbeddedReleases.patchLibrary(PLUGIN)));
        assertNull(releases.files().readPending());
    }

    @Test
    void aStagedPatchReplacesThePanelOnTheSamePortAndKeyAndPrunesAfterTheCommit() throws Exception {
        EmbeddedServerHandle before = start();
        releases.publish(PATCH);
        releases.files().writePending(EmbeddedReleases.update(PLUGIN, PATCH));
        assertTrue(before.close());

        EmbeddedServerHandle after = start();

        assertEquals(before.endpoint(), after.endpoint());
        assertNull(releases.files().readPending());
        assertEquals(PATCH, releases.files().readCommitted().version());
        assertTrue(installed(EmbeddedReleases.patchLibrary(PATCH)));
        assertFalse(installed(EmbeddedReleases.patchLibrary(PLUGIN)));
        assertTrue(runDirectoryIsEmpty());
        after.close();
    }

    @Test
    void aFailedPatchReturnsToThePinnedPayload() throws Exception {
        System.setProperty(EmbeddedServer.FAIL_UPDATE_PROPERTY, "true");
        releases.publish(PATCH);
        releases.files().writePending(EmbeddedReleases.update(PLUGIN, PATCH));

        EmbeddedServerHandle restored = start();

        assertNull(releases.files().readPending());
        assertNull(releases.files().readCommitted());
        assertTrue(installed(EmbeddedReleases.patchLibrary(PLUGIN)));
        assertFalse(installed(EmbeddedReleases.patchLibrary(PATCH)));
        assertTrue(logger.warnings().stream().anyMatch(line -> line.contains("Returning to modl 3.0.0")), logger.warnings().toString());
        restored.close();
    }

    @Test
    void aFailedUpdateReturnsToTheReleaseItCameFrom() throws Exception {
        System.setProperty(EmbeddedServer.FAIL_UPDATE_PROPERTY, "true");
        releases.publish(PATCH);
        releases.publish(NEXT_PATCH);
        releases.files().writePending(EmbeddedReleases.update(PATCH, NEXT_PATCH));

        start().close();

        assertTrue(installed(EmbeddedReleases.patchLibrary(PATCH)));
        assertFalse(installed(EmbeddedReleases.patchLibrary(NEXT_PATCH)));
        assertNull(releases.files().readPending());
    }

    @Test
    void aFailedMigrationWithoutABackupFailsClosedAndKeepsThePendingUpdate() throws Exception {
        System.setProperty(EmbeddedServer.FAIL_UPDATE_PROPERTY, "true");
        releases.publish(PATCH);
        releases.files().writePending(EmbeddedReleases.update(PLUGIN, PATCH).migrating(true));

        ExecutionException failure = assertThrows(ExecutionException.class, this::start);

        assertTrue(failure.getCause().getMessage().contains("so modl cannot return to " + PLUGIN + " by itself. Replace this modl"
                + " with modl " + PATCH), failure.getCause().getMessage());
        UpdateTransaction pending = releases.files().readPending();
        assertEquals(UpdatePhase.MIGRATING, pending.phase());
        assertEquals(1, pending.attempts());
    }

    @Test
    void anUpdateThatUsedUpItsAttemptsWithoutABackupFailsClosedWithoutStartingAgain() throws Exception {
        releases.publish(PATCH);
        UpdateTransaction exhausted = EmbeddedReleases.update(PLUGIN, PATCH).migrating(true);
        while (!exhausted.exhausted()) exhausted = exhausted.nextAttempt();
        releases.files().writePending(exhausted.failed("did not start"));

        for (int start = 0; start < 2; start++) {
            ExecutionException failure = assertThrows(ExecutionException.class, this::start);

            assertTrue(failure.getCause().getMessage().contains("so modl cannot return to " + PLUGIN + " by itself"),
                    failure.getCause().getMessage());
            assertEquals(UpdateTransaction.MAX_ATTEMPTS, releases.files().readPending().attempts());
            assertFalse(installed(EmbeddedReleases.patchLibrary(PATCH)));
        }
        FailedUpdate recorded = releases.files().readLastFailure();
        assertEquals(PLUGIN, recorded.from());
        assertEquals(PATCH, recorded.to());
        assertEquals("did not start", recorded.reason());
        assertFalse(recorded.restored());
    }

    @Test
    void aStagedArchiveThatCannotBeDownloadedStartsTheCurrentVersionAndKeepsTheUpdate() throws Exception {
        Path zip = releases.publish(PATCH);
        byte[] staged = Files.readAllBytes(zip);
        Files.delete(zip);
        releases.files().writePending(EmbeddedReleases.update(PLUGIN, PATCH));

        EmbeddedServerHandle current = start();

        assertTrue(installed(EmbeddedReleases.patchLibrary(PLUGIN)));
        assertFalse(installed(EmbeddedReleases.patchLibrary(PATCH)));
        UpdateTransaction kept = releases.files().readPending();
        assertEquals(UpdatePhase.STAGED, kept.phase());
        assertEquals(0, kept.attempts());
        assertNull(releases.files().readCommitted());
        assertTrue(logger.warnings().stream().anyMatch(line -> line.contains("cannot be prepared")
            && line.contains("needs outbound HTTPS access to") && line.contains("tries the update again on the next start")),
            logger.warnings().toString());
        assertTrue(current.close());

        mirror.publish(PATCH.toString(), EmbeddedReleases.archiveName(PATCH), staged);
        start().close();

        assertEquals(PATCH, releases.files().readCommitted().version());
    }

    @Test
    void aHostFileThatCannotBeReadUsesUpNoAttempt() throws Exception {
        releases.publish(PATCH);
        releases.files().writePending(EmbeddedReleases.update(PLUGIN, PATCH));
        Files.write(releases.files().root().resolve(UpdateFiles.REVOKED_KEYS), new byte[] {'{'});

        assertThrows(ExecutionException.class, this::start);

        UpdateTransaction pending = releases.files().readPending();
        assertEquals(0, pending.attempts());
        assertEquals(UpdateDirection.FORWARD, pending.direction());
    }

    @Test
    void aDamagedStagedArchiveIsDownloadedAgain() throws Exception {
        Path zip = releases.publish(PATCH);
        byte[] good = Files.readAllBytes(zip);
        Files.write(zip, new byte[] {1, 2, 3});
        mirror.publish(PATCH.toString(), EmbeddedReleases.archiveName(PATCH), good);
        releases.files().writePending(EmbeddedReleases.update(PLUGIN, PATCH));

        start().close();

        assertEquals(1, mirror.requests(PATCH.toString(), EmbeddedReleases.archiveName(PATCH)));
        assertEquals(PATCH, releases.files().readCommitted().version());
    }

    @Test
    void aStagedArchiveThatStillDoesNotVerifyAfterADownloadRollsTheUpdateBack() throws Exception {
        Path zip = releases.publish(PATCH);
        Files.write(zip, new byte[] {1, 2, 3});
        mirror.publish(PATCH.toString(), EmbeddedReleases.archiveName(PATCH), new byte[] {4, 5, 6});
        releases.files().writePending(EmbeddedReleases.update(PLUGIN, PATCH));

        EmbeddedServerHandle current = start();

        assertTrue(installed(EmbeddedReleases.patchLibrary(PLUGIN)));
        assertNull(releases.files().readPending());
        assertNull(releases.files().readCommitted());
        assertTrue(logger.warnings().stream().anyMatch(line -> line.contains("Returning to modl 3.0.0")), logger.warnings().toString());
        assertFalse(logger.warnings().stream().anyMatch(line -> line.contains("tries the update again")), logger.warnings().toString());
        assertTrue(current.close());
    }

    @Test
    void aStagedPayloadNeverCrossesThePluginsLine() throws Exception {
        releases.publish(MINOR);
        releases.files().writePending(EmbeddedReleases.update(PLUGIN, MINOR));

        start().close();

        assertTrue(installed(EmbeddedReleases.patchLibrary(PLUGIN)));
        assertFalse(installed(EmbeddedReleases.patchLibrary(MINOR)));
    }

    @Test
    void aCommittedPatchKeepsRunningOnTheNextStart() throws Exception {
        releases.publish(PATCH);
        commit(PATCH);

        start().close();

        assertTrue(installed(EmbeddedReleases.patchLibrary(PATCH)));
        assertFalse(installed(EmbeddedReleases.patchLibrary(PLUGIN)));
    }

    @Test
    void anInstalledUpdateIsNamedWithTheWayBackUntilItsFileIsMovedAway() throws Exception {
        releases.publish(PATCH);
        commit(PATCH);
        String notice = InstalledUpdateNotice.text(PATCH, PLUGIN, releases.files().committedFile());

        assertTrue(start().close());
        assertEquals(1, Collections.frequency(logger.infos(), notice), logger.infos().toString());

        Files.delete(releases.files().committedFile());
        start().close();

        assertEquals(1, Collections.frequency(logger.infos(), notice), logger.infos().toString());
        assertTrue(installed(EmbeddedReleases.patchLibrary(PLUGIN)));
    }

    @Test
    void anInstalledUpdateKeepsStartingAfterItsKeyWasRevoked() throws Exception {
        releases.publish(PATCH);
        commit(PATCH);
        releases.revokeTheSigner();

        start().close();

        assertTrue(installed(EmbeddedReleases.patchLibrary(PATCH)));
        assertEquals(PATCH, releases.files().readCommitted().version());
    }

    @Test
    void aRollbackToAnInstalledVersionStartsAfterItsKeyWasRevoked() throws Exception {
        releases.publish(PATCH);
        releases.files().writePending(EmbeddedReleases.update(PATCH, NEXT_PATCH).rollingBack());
        releases.revokeTheSigner();

        start().close();

        assertTrue(installed(EmbeddedReleases.patchLibrary(PATCH)));
        assertNull(releases.files().readPending());
    }

    @Test
    void anUpdateWhoseKeyWasRevokedBeforeItsFirstStartIsRolledBack() throws Exception {
        releases.publish(PATCH);
        releases.mirror(mirror, PATCH);
        releases.files().writePending(EmbeddedReleases.update(PLUGIN, PATCH));
        releases.revokeTheSigner();

        start().close();

        assertTrue(installed(EmbeddedReleases.patchLibrary(PLUGIN)));
        assertFalse(installed(EmbeddedReleases.patchLibrary(PATCH)));
        assertNull(releases.files().readPending());
        assertNull(releases.files().readCommitted());
    }

    @Test
    void theFallbackIsJudgedWithTheNormalWindowAgain() throws Exception {
        System.setProperty(EmbeddedServer.FAIL_UPDATE_PROPERTY, "true");
        WindowAtFallback window = new WindowAtFallback();
        try (EmbeddedReleases watched = new EmbeddedReleases(temp.resolve("watched"), releases.paths(), window)) {
            watched.dropInBase();
            watched.publish(PATCH);
            watched.files().writePending(EmbeddedReleases.update(PLUGIN, PATCH));
            assembly = watched.assembly(EmbeddedSettings.builder().port(EmbeddedServerHostTest.freePort())
                    .bindAddress("127.0.0.1").build());
            window.follow(assembly.progress());

            start().close();
        }

        assertEquals(AttemptClock.EMBEDDED_IDLE_SECONDS, window.seconds());
    }

    @Test
    void aCommittedPatchWhoseFilesAreGoneFailsWithoutFallingBack() throws Exception {
        releases.publish(PATCH);
        commit(PATCH);
        Files.delete(releases.files().versionDirectory(PATCH).resolve(EmbeddedReleases.archiveName(PATCH)));

        ExecutionException failure = assertThrows(ExecutionException.class, this::start);

        assertTrue(failure.getCause().getMessage().contains("could not download"), failure.getCause().getMessage());
        assertEquals(PATCH, releases.files().readCommitted().version());
    }

    @Test
    void aStalledAttemptRollsBackOnTheNextStart() throws Exception {
        releases.publish(PATCH);
        releases.files().writePending(EmbeddedReleases.update(PLUGIN, PATCH));
        StartJournal journal = new StartJournal(releases.files(), Clock.systemUTC(), logger);
        PayloadPlan attempt = journal.plan(PLUGIN);
        journal.begin(attempt);

        journal.recordStall("The built-in panel made no progress for 900 seconds while it was updating.");

        PayloadPlan next = journal.plan(PLUGIN);
        assertTrue(attempt.attemptsUpdate());
        assertTrue(next.rollsBack());
        assertEquals(PLUGIN, next.version());
        assertTrue(releases.files().readPending().failure().contains("no progress"));
    }

    @Test
    void aStallWithoutAnUpdateAttemptChangesNothing() throws Exception {
        StartJournal journal = new StartJournal(releases.files(), Clock.systemUTC(), logger);
        journal.begin(journal.plan(PLUGIN));
        releases.files().writePending(EmbeddedReleases.update(PLUGIN, PATCH));

        journal.recordStall("late stall");

        assertNull(releases.files().readPending().failure());
    }

    private void commit(ReleaseVersion version) throws IOException {
        releases.files().writeCommitted(CommittedUpdate.of(EmbeddedReleases.update(PLUGIN, version), COMMITTED_AT));
    }

    private boolean installed(String library) {
        return Files.exists(releases.paths().getLibraryDirectory().resolve(library));
    }

    private boolean runDirectoryIsEmpty() throws IOException {
        Path run = releases.files().runDirectory();
        if (!Files.isDirectory(run)) return true;
        try (Stream<Path> copies = Files.list(run)) {
            return !copies.findAny().isPresent();
        }
    }

    private EmbeddedServerHandle start() throws Exception {
        return assembly.launch(NO_RESTARTS).get(START_SECONDS, TimeUnit.SECONDS);
    }

    private static final class WindowAtFallback implements PluginLogger {
        private volatile StartupProgress progress;
        private volatile long seconds;

        private void follow(StartupProgress followed) {
            progress = followed;
        }

        private long seconds() {
            return seconds;
        }

        @Override
        public void info(String message) {
        }

        @Override
        public void warning(String message) {
            if (message.contains("Returning to")) seconds = progress.since(progress.nowNanos()).windowSeconds();
        }

        @Override
        public void severe(String message) {
        }
    }
}
