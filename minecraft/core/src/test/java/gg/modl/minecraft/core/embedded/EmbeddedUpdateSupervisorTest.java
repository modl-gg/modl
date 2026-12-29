package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.selfupdate.SelfUpdateException;
import gg.modl.update.host.HostLocks;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.TestReleases;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import gg.modl.minecraft.core.embedded.payload.DownloadProgress;
import gg.modl.minecraft.core.embedded.payload.LibraryRetention;
import gg.modl.minecraft.core.embedded.payload.VerifiedArchive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Collections;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static gg.modl.minecraft.core.embedded.EmbeddedReleases.MINOR;
import static gg.modl.minecraft.core.embedded.EmbeddedReleases.PATCH;
import static gg.modl.minecraft.core.embedded.EmbeddedReleases.PLUGIN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddedUpdateSupervisorTest {
    private static final long WAIT_SECONDS = 10;

    @TempDir
    Path temp;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final CountDownLatch restarted = new CountDownLatch(1);
    private final AtomicReference<Thread> restartedOn = new AtomicReference<>();
    private final AtomicReference<PanelRestartReason> restartReason = new AtomicReference<>();
    private EmbeddedServerPaths paths;
    private EmbeddedReleases releases;
    private ReleaseMirrorFixture mirror;
    private EmbeddedUpdateSupervisor supervisor;
    private EmbeddedHostedPanel hostedPanel;

    @BeforeEach
    void startSupervisor() throws Exception {
        paths = EmbeddedServerPaths.forPluginDataFolder(temp.resolve("modl"));
        releases = new EmbeddedReleases(temp.resolve("work"), paths, logger);
        releases.dropInBase();
        mirror = ReleaseMirrorFixture.start();
        OwnedDirectories directories = OwnedDirectories.forPaths(paths, releases.files(), Collections::emptySet, logger);
        ReleaseArtifacts artifacts = releases.artifacts(releases.keys(),
                Collections.singletonMap(ForwardedSwitches.BASE_URL, mirror.baseUrl()), directories,
                new StartupProgress(System::nanoTime, () -> { }));
        try (VerifiedArchive running = artifacts.pinned(() -> false)) {
            running.payload().install(new DownloadProgress(logger, System::nanoTime, () -> { }), () -> false, LibraryRetention.REMOVE_STALE);
        }
        StartJournal journal = new StartJournal(releases.files(), Clock.systemUTC(), logger);
        supervisor = new EmbeddedUpdateSupervisor(artifacts, journal, System::nanoTime, logger);
        hostedPanel = new EmbeddedHostedPanel(artifacts, journal, supervisor);
    }

    @AfterEach
    void stopSupervisor() throws IOException {
        supervisor.shutdown();
        mirror.close();
        releases.close();
    }

    @Test
    void preparingAPatchInstallsItsLibrariesBesideTheRunningOnes() throws Exception {
        releases.publish(PATCH);

        supervisor.prepareAsync(PATCH.toString()).toCompletableFuture().get(WAIT_SECONDS, TimeUnit.SECONDS);

        assertTrue(Files.exists(paths.getLibraryDirectory().resolve(EmbeddedReleases.patchLibrary(PATCH))));
        assertTrue(Files.exists(paths.getLibraryDirectory().resolve(EmbeddedReleases.patchLibrary(PLUGIN))));
        assertTrue(logger.infos().contains("Prepared modl 3.0.1. The built-in panel restarts to finish the update."),
                logger.infos().toString());
    }

    @Test
    void preparingAPatchDownloadsWhatTheBackendDidNotStage() throws Exception {
        releases.publish(PATCH);
        releases.mirror(mirror, PATCH);
        Files.delete(releases.files().versionDirectory(PATCH).resolve(EmbeddedReleases.archiveName(PATCH)));

        supervisor.prepare(PATCH.toString());

        assertEquals(1, mirror.requests(PATCH.toString(), EmbeddedReleases.archiveName(PATCH)));
    }

    @Test
    void anotherLineIsRefused() throws Exception {
        releases.publish(MINOR);

        CompletionException refused = assertThrows(CompletionException.class,
                () -> supervisor.prepareAsync(MINOR.toString()).toCompletableFuture().join());

        assertTrue(refused.getCause().getMessage().contains("Replace the modl plugin jar with modl 3.1.0"),
                refused.getCause().getMessage());
    }

    @Test
    void aReleaseCandidateIsNeverInstalledUnderAnotherPluginVersion() throws Exception {
        ReleaseVersion candidate = ReleaseVersion.parse("3.0.1-rc.1");
        releases.publish(candidate);

        IOException refused = assertThrows(IOException.class, () -> supervisor.prepare(candidate.toString()));

        assertTrue(refused.getMessage().contains("Replace the modl plugin jar"), refused.getMessage());
    }

    @Test
    void aReleaseThatIsNotNewerThanThePluginIsRefused() {
        assertThrows(IOException.class, () -> supervisor.prepare(PLUGIN.toString()));
        assertThrows(IOException.class, () -> supervisor.prepare("../../3.0.1"));
    }

    @Test
    void thePanelOfANewLineIsReadyBeforeThePluginIsReplacedAndNothingIsStaged() throws Exception {
        releases.publish(MINOR);
        releases.mirror(mirror, MINOR);
        Files.delete(releases.files().versionDirectory(MINOR).resolve(EmbeddedReleases.archiveName(MINOR)));
        Files.delete(releases.files().envelope(MINOR));

        hostedPanel.prepare(MINOR, () -> false);
        hostedPanel.prepare(MINOR, () -> false);

        assertTrue(Files.exists(paths.getLibraryDirectory().resolve(EmbeddedReleases.patchLibrary(MINOR))));
        assertTrue(Files.exists(paths.getLibraryDirectory().resolve(EmbeddedReleases.patchLibrary(PLUGIN))));
        assertTrue(Files.isRegularFile(releases.files().versionDirectory(MINOR).resolve(EmbeddedReleases.archiveName(MINOR))));
        assertEquals(1, mirror.requests(MINOR.toString(), EmbeddedReleases.archiveName(MINOR)));
        assertNull(releases.files().readState().pending());
        assertFalse(HostLocks.heldInThisProcess(releases.files().versionDirectory(MINOR)));
    }

    @Test
    void aPanelThatCannotBeFetchedNamesWhy() throws Exception {
        SelfUpdateException missing = assertThrows(SelfUpdateException.class, () -> hostedPanel.prepare(MINOR, () -> false));
        assertEquals(PluginUpdateProblem.DOWNLOAD_FAILED, missing.problem());

        releases.publish(MINOR);
        releases.mirror(mirror, MINOR);
        Files.delete(releases.files().versionDirectory(MINOR).resolve(EmbeddedReleases.archiveName(MINOR)));
        mirror.publish(MINOR.toString(), EmbeddedReleases.archiveName(MINOR), new byte[] {1});
        SelfUpdateException damaged = assertThrows(SelfUpdateException.class, () -> hostedPanel.prepare(MINOR, () -> false));
        assertEquals(PluginUpdateProblem.RELEASE_REJECTED, damaged.problem());
    }

    @Test
    void aReleaseTheBuiltInPanelCannotRunIsRefusedBeforeAnythingIsDownloaded() throws Exception {
        hostedPanel.requireUpdatable(releases.signed(TestReleases.manifest(MINOR.toString())));

        SelfUpdateException java = assertThrows(SelfUpdateException.class,
                () -> hostedPanel.requireUpdatable(releases.signed(TestReleases.manifest(MINOR.toString()).minJava(99))));
        SelfUpdateException path = assertThrows(SelfUpdateException.class,
                () -> hostedPanel.requireUpdatable(releases.signed(TestReleases.manifest(MINOR.toString()).minUpgradeFrom(PATCH))));

        assertEquals(PluginUpdateProblem.REQUIREMENT_UNMET, java.problem());
        assertEquals(PluginUpdateProblem.UPGRADE_PATH, path.problem());
        assertEquals("it needs modl 3.0.1 first", path.getMessage());
    }

    @Test
    void aRestartRunsOnTheHostsOwnThread() throws Exception {
        releases.files().writePending(EmbeddedReleases.update(PLUGIN, PATCH));

        supervisor.restartWith(this::restart).run();

        assertTrue(restarted.await(WAIT_SECONDS, TimeUnit.SECONDS));
        assertEquals(PanelRestartReason.UPDATE, restartReason.get());
        assertEquals(EmbeddedUpdateSupervisor.THREAD_NAME, restartedOn.get().getName());
        assertEquals(EmbeddedUpdateSupervisor.class.getClassLoader(), restartedOn.get().getContextClassLoader());
    }

    @Test
    void aRestartWithoutAStagedUpdateNeverStopsThePanel() throws Exception {
        supervisor.restartWith(this::restart).run();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (logger.warnings().isEmpty() && System.nanoTime() < deadline) Thread.sleep(10);

        assertEquals(1, restarted.getCount());
        assertTrue(logger.warnings().get(0).contains("no staged update"), logger.warnings().toString());
    }

    private void restart(PanelRestartReason reason) {
        restartReason.set(reason);
        restartedOn.set(Thread.currentThread());
        restarted.countDown();
    }
}
