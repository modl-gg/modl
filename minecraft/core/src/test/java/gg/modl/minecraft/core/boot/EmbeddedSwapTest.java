package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.embedded.EmbeddedServerException;
import gg.modl.minecraft.core.embedded.EmbeddedServerHandle;
import gg.modl.minecraft.core.embedded.PanelRestartReason;
import gg.modl.minecraft.core.embedded.PanelRestarts;
import gg.modl.minecraft.core.embedded.StartupProgress;
import gg.modl.minecraft.core.embedded.TestEmbeddedHandles;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddedSwapTest {
    private static final BackendEndpoint ENDPOINT = BackendEndpoint.of("http://127.0.0.1:8080", "internal-key");
    private static final BackendEndpoint MOVED = BackendEndpoint.of("http://127.0.0.1:50123", "internal-key");
    private static final long WAIT_SECONDS = 10;

    @TempDir
    Path folder;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final AtomicBoolean firstClosed = new AtomicBoolean();
    private final AtomicReference<String> replacementThread = new AtomicReference<>();
    private final CompletableFuture<EmbeddedServerHandle> replacement = new CompletableFuture<>();
    private final List<String> availability = new CopyOnWriteArrayList<>();
    private final List<BackendEndpoint> adopted = new CopyOnWriteArrayList<>();
    private final List<Boolean> closedBeforeUnload = new CopyOnWriteArrayList<>();
    private final List<Integer> launchesBeforeUnload = new CopyOnWriteArrayList<>();
    private final List<WeakReference<ClassLoader>> unloaded = new CopyOnWriteArrayList<>();
    private final AtomicReference<String> unloadThread = new AtomicReference<>();
    private CompletableFuture<Void> unloading = CompletableFuture.completedFuture(null);
    private FakePanelLauncher launcher;
    private EmbeddedBackendSource source;

    @BeforeEach
    void startPanel() throws Exception {
        CompletableFuture<EmbeddedServerHandle> first = CompletableFuture.completedFuture(
                TestEmbeddedHandles.running(folder.resolve("first"), ENDPOINT, logger, () -> firstClosed.set(true)));
        launcher = new FakePanelLauncher(number -> {
            if (number == 0) return first;
            replacementThread.set(Thread.currentThread().getName());
            return replacement;
        });
        source = sourceOf(launcher);
        source.start(new RecordingAvailability());
        assertEquals(ENDPOINT, source.endpoint().get(WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @AfterEach
    void stopPanel() {
        source.shutdown();
    }

    @Test
    void theOldPanelStopsBeforeTheNewOneStartsOnTheRestartThreadAndIsReachedAtItsOwnAddress() throws Exception {
        launcher.restarts.request(PanelRestartReason.UPDATE);
        await(() -> launcher.launches.get() == 2);

        assertTrue(firstClosed.get());
        assertEquals(EmbeddedBackendSource.RESTART_THREAD, replacementThread.get());
        assertEquals(Collections.singletonList("restarting"), availability);
        assertTrue(logger.infos().contains("Restarting the built-in panel to finish the update..."), logger.infos().toString());
        replacement.complete(TestEmbeddedHandles.running(folder.resolve("second"), MOVED, logger, () -> { }));
        await(() -> availability.size() == 2);

        assertEquals(Arrays.asList("restarting", "restarted"), availability);
        assertEquals(Collections.singletonList(MOVED), adopted);
        assertEquals(MOVED, source.endpoint().join());
    }

    @Test
    void theClosedPanelCanBeUnloadedWhileItsReplacementIsStillStarting() throws Exception {
        AtomicReference<WeakReference<ClassLoader>> firstLoader = new AtomicReference<>();
        FakePanelLauncher launches = new FakePanelLauncher(number -> number == 0 ? panelNoting(firstLoader) : replacement);
        EmbeddedBackendSource restarting = sourceOf(launches);
        restarting.start(new RecordingAvailability());
        restarting.endpoint().get(WAIT_SECONDS, TimeUnit.SECONDS);

        restarting.restart();
        await(() -> launches.launches.get() == 2);

        await(() -> isUnloaded(firstLoader.get()));
        assertFalse(replacement.isDone());
        assertEquals(1, unloaded.size());
        assertTrue(unloaded.get(0).refersTo(null));
        restarting.shutdown();
    }

    @Test
    void theClosedPanelIsUnloadedOnTheRestartThreadBeforeItsReplacementLoadsAndNeverOnTheFirstStart() throws Exception {
        assertEquals(Collections.emptyList(), launchesBeforeUnload);

        launcher.restarts.request(PanelRestartReason.UPDATE);
        await(() -> launcher.launches.get() == 2);

        assertEquals(Collections.singletonList(true), closedBeforeUnload);
        assertEquals(Collections.singletonList(1), launchesBeforeUnload);
        assertEquals(EmbeddedBackendSource.RESTART_THREAD, unloadThread.get());
    }

    @Test
    void stoppingTheServerDoesNotWaitForTheUnloadAndStartsNoReplacement() throws Exception {
        unloading = new CompletableFuture<>();
        launcher.restarts.request(PanelRestartReason.UPDATE);
        await(() -> launchesBeforeUnload.size() == 1);

        assertTimeoutPreemptively(Duration.ofSeconds(WAIT_SECONDS), source::shutdown);
        unloading.complete(null);
        await(() -> !restartThreadRuns());

        assertEquals(1, launcher.launches.get());
    }

    @Test
    void aPanelThatNeverStartedIsNotWaitedFor() throws Exception {
        source.restart();
        await(() -> launcher.launches.get() == 2);
        replacement.completeExceptionally(new EmbeddedServerException("port in use"));
        await(() -> availability.size() == 2);

        source.restart();
        await(() -> launcher.launches.get() == 3);

        assertEquals(1, unloaded.size());
    }

    @Test
    void repeatedRestartRequestsFromOnePanelRestartItOnce() throws Exception {
        PanelRestarts firstPanel = launcher.restarts;

        firstPanel.request(PanelRestartReason.UPDATE);
        firstPanel.request(PanelRestartReason.UPDATE);
        await(() -> launcher.launches.get() == 2);
        replacement.complete(TestEmbeddedHandles.running(folder.resolve("second"), ENDPOINT, logger, () -> { }));
        await(() -> availability.size() == 2);
        firstPanel.request(PanelRestartReason.UPDATE);
        TimeUnit.MILLISECONDS.sleep(100);

        assertEquals(2, launcher.launches.get());
        assertEquals(Arrays.asList("restarting", "restarted"), availability);
    }

    @Test
    void aFailedReplacementReportsTheReasonAndTheWayBack() throws Exception {
        launcher.restarts.request(PanelRestartReason.UPDATE);
        await(() -> launcher.launches.get() == 2);

        replacement.completeExceptionally(new EmbeddedServerException("boom"));
        await(() -> availability.size() == 2);

        assertEquals("failed: The built-in panel did not start again for the update (boom). Restart the Minecraft server to finish"
                + " or roll back the update.", availability.get(1));
    }

    @Test
    void aDatabaseMoveRestartNamesTheMoveInItsLines() throws Exception {
        launcher.restarts.request(PanelRestartReason.DATABASE_MOVE);
        await(() -> launcher.launches.get() == 2);

        assertTrue(logger.infos().contains("Restarting the built-in panel to finish moving the database..."), logger.infos().toString());
        replacement.completeExceptionally(new EmbeddedServerException("unreachable"));
        await(() -> availability.size() == 2);

        assertTrue(availability.get(1).endsWith("Restart the Minecraft server to finish moving the database."), availability.toString());
    }

    @Test
    void aPanelThatStoppedAnsweringIsRestartedAndNothingElse() throws Exception {
        assertTrue(source.shouldAnswer());

        source.restart();
        await(() -> launcher.launches.get() == 2);

        assertTrue(firstClosed.get());
        assertTrue(logger.infos().contains("The built-in panel stopped answering. Restarting it..."), logger.infos().toString());
        assertFalse(source.shouldAnswer());
        replacement.complete(TestEmbeddedHandles.running(folder.resolve("second"), ENDPOINT, logger, () -> { }));
        await(source::shouldAnswer);
        assertEquals(Arrays.asList("restarting", "restarted"), availability);
    }

    @Test
    void aFailedRestartOfASilentPanelIsTriedAgain() throws Exception {
        source.restart();
        await(() -> launcher.launches.get() == 2);
        replacement.completeExceptionally(new EmbeddedServerException("port in use"));
        await(() -> availability.size() == 2);

        assertTrue(source.shouldAnswer());
        assertFalse(source.answers());
    }

    @Test
    void aFailedUpdateIsNotTriedAgain() throws Exception {
        launcher.restarts.request(PanelRestartReason.UPDATE);
        await(() -> launcher.launches.get() == 2);
        replacement.completeExceptionally(new EmbeddedServerException("boom"));
        await(() -> availability.size() == 2);

        assertFalse(source.shouldAnswer());
    }

    @Test
    void shuttingDownDuringARestartCancelsTheReplacementAndReportsNothingMore() throws Exception {
        launcher.restarts.request(PanelRestartReason.UPDATE);
        await(() -> launcher.launches.get() == 2);

        source.shutdown();

        assertTrue(replacement.isCancelled());
        TimeUnit.MILLISECONDS.sleep(100);
        assertEquals(Collections.singletonList("restarting"), availability);
    }

    @Test
    void aStoppedSourceNeverRestarts() throws Exception {
        source.shutdown();

        launcher.restarts.request(PanelRestartReason.UPDATE);
        TimeUnit.MILLISECONDS.sleep(100);

        assertEquals(1, launcher.launches.get());
        assertTrue(availability.isEmpty());
    }

    private EmbeddedBackendSource sourceOf(FakePanelLauncher panels) {
        return new EmbeddedBackendSource(panels, new StartupWatch(new StartupProgress(System::nanoTime, () -> { }), () -> false, logger,
                folder.resolve("server.log")), endpoint -> false, System::nanoTime, this::unload, logger);
    }

    private void unload(WeakReference<ClassLoader> closed) {
        unloaded.add(closed);
        closedBeforeUnload.add(firstClosed.get());
        launchesBeforeUnload.add(launcher.launches.get());
        unloadThread.set(Thread.currentThread().getName());
        unloading.join();
    }

    private CompletableFuture<EmbeddedServerHandle> panelNoting(AtomicReference<WeakReference<ClassLoader>> loader) {
        try {
            return CompletableFuture.completedFuture(TestEmbeddedHandles.starting(folder.resolve("noted"), ENDPOINT, logger,
                    started -> loader.set(new WeakReference<>(started))));
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static boolean restartThreadRuns() {
        return Thread.getAllStackTraces().keySet().stream().anyMatch(thread -> thread.getName().equals(EmbeddedBackendSource.RESTART_THREAD));
    }

    private static boolean isUnloaded(WeakReference<ClassLoader> loader) {
        System.gc();
        return loader.get() == null;
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) TimeUnit.MILLISECONDS.sleep(10);
        assertTrue(condition.getAsBoolean());
    }

    private final class RecordingAvailability implements BackendAvailability {
        @Override
        public void restarting() {
            availability.add("restarting");
        }

        @Override
        public void restarted(BackendEndpoint endpoint) {
            availability.add("restarted");
            adopted.add(endpoint);
        }

        @Override
        public void restartFailed(StartupFailure failure) {
            availability.add("failed: " + failure.getReason() + " " + failure.getRemedy());
        }
    }
}
