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

import java.nio.file.Path;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddedSwapTest {
    private static final BackendEndpoint ENDPOINT = BackendEndpoint.of("http://127.0.0.1:8080", "internal-key");
    private static final long WAIT_SECONDS = 10;

    @TempDir
    Path folder;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final AtomicBoolean firstClosed = new AtomicBoolean();
    private final AtomicReference<String> replacementThread = new AtomicReference<>();
    private final CompletableFuture<EmbeddedServerHandle> replacement = new CompletableFuture<>();
    private final List<String> availability = new CopyOnWriteArrayList<>();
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
        source = new EmbeddedBackendSource(launcher, new StartupWatch(new StartupProgress(System::nanoTime, () -> { }), () -> false, logger,
                folder.resolve("server.log")),
                logger);
        source.start(new RecordingAvailability());
        assertEquals(ENDPOINT, source.endpoint().get(WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @AfterEach
    void stopPanel() {
        source.shutdown();
    }

    @Test
    void theOldPanelStopsBeforeTheNewOneStartsOnTheRestartThreadAndTheEndpointStays() throws Exception {
        launcher.restarts.request(PanelRestartReason.UPDATE);
        await(() -> launcher.launches.get() == 2);

        assertTrue(firstClosed.get());
        assertEquals(EmbeddedBackendSource.RESTART_THREAD, replacementThread.get());
        assertEquals(Collections.singletonList("restarting"), availability);
        assertTrue(logger.infos().contains("Restarting the built-in panel to finish the update..."), logger.infos().toString());
        replacement.complete(TestEmbeddedHandles.running(folder.resolve("second"), ENDPOINT, logger, () -> { }));
        await(() -> availability.size() == 2);

        assertEquals(Arrays.asList("restarting", "restarted"), availability);
        assertEquals(ENDPOINT, source.endpoint().join());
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
        public void restarted() {
            availability.add("restarted");
        }

        @Override
        public void restartFailed(StartupFailure failure) {
            availability.add("failed: " + failure.getReason() + " " + failure.getRemedy());
        }
    }
}
