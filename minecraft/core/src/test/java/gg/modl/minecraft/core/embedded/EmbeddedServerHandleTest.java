package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.update.host.EmbeddedHostContract.Outputs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddedServerHandleTest {
    private static final BackendEndpoint ENDPOINT = BackendEndpoint.of("http://127.0.0.1:8080", "internal-key");

    @TempDir
    Path folder;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();

    @Test
    void aPanelThatNeverStopsIsLeftBehindAndItsLockIsFree() throws Exception {
        CountDownLatch never = new CountDownLatch(1);
        EmbeddedServerHandle stuck = TestEmbeddedHandles.running(folder, ENDPOINT, logger, () -> awaitUninterruptibly(never), 1_000);

        assertTrue(stuck.close());

        assertEquals(Collections.singletonList("The built-in panel still has not stopped after 1 seconds. modl leaves it behind."),
                logger.warnings());
        assertTrue(TestEmbeddedHandles.running(folder, ENDPOINT, logger, () -> { }).close());
        never.countDown();
    }

    @Test
    void thePluginUsesThePortThatThePanelKeepsForIt() throws Exception {
        Outputs outputs = new Outputs(ENDPOINT.baseUrl(), "http://127.0.0.1:50123", ENDPOINT.baseUrl(), "3.0.0", false);

        EmbeddedServerHandle handle = TestEmbeddedHandles.reporting(folder, ENDPOINT, outputs, logger, () -> { }, 1_000);

        assertEquals(BackendEndpoint.of("http://127.0.0.1:50123", "internal-key"), handle.endpoint());
        handle.close();
    }

    @Test
    void anOlderPanelIsReachedThroughItsPublicPort() throws Exception {
        EmbeddedServerHandle handle = TestEmbeddedHandles.running(folder, ENDPOINT, logger, () -> { });

        assertEquals(ENDPOINT, handle.endpoint());
        handle.close();
    }

    @Test
    void onlyTheThreadThatClosesThePanelCarriesItsClassLoader() throws Exception {
        List<String> carriers = new CopyOnWriteArrayList<>();
        EmbeddedServerHandle handle = TestEmbeddedHandles.running(folder, ENDPOINT, logger,
                () -> carriers.addAll(threadsCarrying(Thread.currentThread().getContextClassLoader())));

        assertTrue(handle.close());

        assertEquals(Collections.singletonList("modl-embedded-server-close"), carriers);
    }

    private static List<String> threadsCarrying(ClassLoader loader) {
        return Thread.getAllStackTraces().keySet().stream().filter(thread -> thread.getContextClassLoader() == loader)
                .map(Thread::getName).collect(Collectors.toList());
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }
}
