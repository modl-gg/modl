package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.connection.BackendEndpointResolver;
import gg.modl.minecraft.core.connection.config.RemoteSettings;
import gg.modl.minecraft.core.embedded.EmbeddedServerException;
import gg.modl.minecraft.core.embedded.EmbeddedServerHandle;
import gg.modl.minecraft.core.embedded.StartupProgress;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackendSourceTest {
    @TempDir
    Path dataFolder;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();

    @Test
    void anEmbeddedStartFailureSurfacesItsMessage() {
        BackendSource source = embedded(failedStart("Port 8080 is already in use."));
        source.start(BackendAvailability.IGNORED);

        assertEquals("Port 8080 is already in use.", failureOf(source.endpoint()).getMessage());
    }

    @Test
    void theEndpointIsPendingWhileTheEmbeddedServerStartsAndNeverBlocksTheCaller() {
        CompletableFuture<EmbeddedServerHandle> launch = new CompletableFuture<>();
        BackendSource source = embedded(launch);
        source.start(BackendAvailability.IGNORED);

        CompletableFuture<BackendEndpoint> endpoint = source.endpoint();

        assertFalse(endpoint.isDone());
        assertSame(endpoint, source.endpoint());
        source.shutdown();
        assertTrue(launch.isCancelled());
        assertTrue(endpoint.isCompletedExceptionally());
    }

    @Test
    void aStalledStartIsAbandonedAndReportsTheStall() throws Exception {
        CompletableFuture<EmbeddedServerHandle> launch = new CompletableFuture<>();
        AtomicLong now = new AtomicLong();
        StartupProgress progress = new StartupProgress(() -> now.addAndGet(TimeUnit.SECONDS.toNanos(10)), () -> { });
        BackendSource source = new EmbeddedBackendSource(FakePanelLauncher.always(launch),
                new StartupWatch(progress, () -> false, logger, dataFolder.resolve("server.log"), 1), logger);
        source.start(BackendAvailability.IGNORED);

        ExecutionException stalled = assertThrows(ExecutionException.class, () -> source.endpoint().get(10, TimeUnit.SECONDS));

        assertTrue(stalled.getCause().getMessage().contains("no startup progress for 180 seconds"), stalled.getCause().getMessage());
        assertTrue(launch.isCancelled());
    }

    @Test
    void aStalledStartRecordsTheStallSoTheNextStartRollsBack() {
        CompletableFuture<EmbeddedServerHandle> launch = new CompletableFuture<>();
        AtomicLong now = new AtomicLong();
        StartupProgress progress = new StartupProgress(() -> now.addAndGet(TimeUnit.SECONDS.toNanos(10)), () -> { });
        FakePanelLauncher launcher = FakePanelLauncher.always(launch);
        BackendSource source = new EmbeddedBackendSource(launcher,
                new StartupWatch(progress, () -> false, logger, dataFolder.resolve("server.log"), 1), logger);
        source.start(BackendAvailability.IGNORED);

        assertThrows(ExecutionException.class, () -> source.endpoint().get(10, TimeUnit.SECONDS));
        List<String> recorded = launcher.stalls;

        assertEquals(1, recorded.size());
        assertTrue(recorded.get(0).contains("no startup progress"), recorded.toString());
    }

    @Test
    void aStoppedEmbeddedSourceNeverRelaunches() {
        FakePanelLauncher launcher = FakePanelLauncher.always(failedStart("unused"));
        BackendSource source = embedded(launcher);

        source.shutdown();
        source.start(BackendAvailability.IGNORED);

        assertEquals(0, launcher.launches.get());
        assertEquals(1, launcher.shutdowns.get());
        assertEquals("The built-in panel is not running.", failureOf(source.endpoint()).getMessage());
    }

    @Test
    void shuttingDownCancelsALaunchThatHasNotFinished() {
        CompletableFuture<EmbeddedServerHandle> launch = new CompletableFuture<>();
        BackendSource source = embedded(launch);
        source.start(BackendAvailability.IGNORED);

        source.shutdown();

        assertTrue(launch.isCancelled());
    }

    @Test
    void aRemoteServerNamesTheInstanceKeyInItsRemedy() {
        RemoteSettings remote = RemoteSettings.builder().url("https://modl.example.com/modl").apiKey("modl_key").build();
        BackendSource source = new RemoteBackendSource(remote, BackendEndpointResolver.fromEnvironment(), "connection.yml", logger,
                () -> Optional.of("modl_key"));

        assertNull(source.currentPanelUrl());
        assertTrue(source.rejectedCredentialsRemedy().contains("remote.api-key"));
    }

    private BackendSource embedded(CompletableFuture<EmbeddedServerHandle> start) {
        return embedded(FakePanelLauncher.always(start));
    }

    private BackendSource embedded(FakePanelLauncher launcher) {
        return new EmbeddedBackendSource(launcher, new StartupWatch(new StartupProgress(System::nanoTime, () -> { }), () -> false, logger,
                dataFolder.resolve("server.log")),
                logger);
    }

    private static EmbeddedServerException failureOf(CompletableFuture<BackendEndpoint> endpoint) {
        CompletionException failure = assertThrows(CompletionException.class, endpoint::join);
        return assertInstanceOf(EmbeddedServerException.class, failure.getCause());
    }

    private static CompletableFuture<EmbeddedServerHandle> failedStart(String message) {
        CompletableFuture<EmbeddedServerHandle> future = new CompletableFuture<>();
        future.completeExceptionally(new EmbeddedServerException(message));
        return future;
    }
}
