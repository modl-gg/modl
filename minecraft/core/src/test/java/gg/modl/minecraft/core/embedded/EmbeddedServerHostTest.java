package gg.modl.minecraft.core.embedded;

import com.alessiodp.libby.download.ArtifactDownloader;
import com.alessiodp.libby.download.RetryPolicy;
import com.alessiodp.libby.logging.Logger;
import gg.modl.backend.embedded.EmbeddedServer;
import gg.modl.minecraft.core.connection.config.EmbeddedSettings;
import gg.modl.minecraft.core.embedded.payload.DebugLogAdapter;
import gg.modl.minecraft.core.embedded.payload.MavenArtifact;
import gg.modl.minecraft.core.embedded.payload.MavenCentralDownloader;
import gg.modl.minecraft.core.embedded.payload.MavenRepositoryFixture;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddedServerHostTest {
    private static final long WAIT_MILLIS = 10_000;
    private static final long PORT_WAIT_MILLIS = 300;
    private static final long START_SECONDS = 30;
    private static final long SECOND_START_WAIT_MILLIS = 750;
    private static final byte[] SPRING_JAR = "spring-classes".getBytes(StandardCharsets.UTF_8);
    private static final PanelRestarts NO_RESTARTS = reason -> { };

    @TempDir
    Path temp;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private EmbeddedReleases releases;

    @BeforeEach
    void dropInTheBasePayload() throws IOException {
        releases = new EmbeddedReleases(temp.resolve("work"), EmbeddedServerPaths.forPluginDataFolder(temp.resolve("modl")), logger);
        releases.dropInBase();
    }

    @AfterEach
    void clearFakeServerState() throws IOException {
        releases.close();
        System.clearProperty(EmbeddedServer.CLOSED_PROPERTY);
        System.clearProperty(EmbeddedServer.INTERNAL_KEY_PROPERTY);
        System.clearProperty(EmbeddedServer.STARTING_PROPERTY);
        System.clearProperty(EmbeddedServer.HOLD_PROPERTY);
        System.clearProperty(EmbeddedServer.FAIL_PROPERTY);
        System.clearProperty(EmbeddedServer.NO_OUTPUTS_PROPERTY);
    }

    @Test
    void startsThePayloadInAnIsolatedLoaderAndClosesIt() throws Exception {
        int port = freePort();
        EmbeddedServerHandle handle = host(loopback(port)).start().get(START_SECONDS, TimeUnit.SECONDS);

        assertEquals("http://127.0.0.1:" + port, handle.endpoint().baseUrl());
        assertEquals(System.getProperty(EmbeddedServer.INTERNAL_KEY_PROPERTY), handle.endpoint().getApiKey());
        assertEquals(64, handle.endpoint().getApiKey().length());
        assertEquals("http://localhost:" + port, handle.publicUrl());
        assertTrue(logger.infos().stream().anyMatch(line -> line.contains("The built-in panel is listening on port " + port)));

        handle.close();

        assertEquals("true", System.getProperty(EmbeddedServer.CLOSED_PROPERTY));
        assertEquals("", handle.publicUrl());
    }

    @Test
    void theServersProgressBudgetWidensTheStallWindow() throws Exception {
        EmbeddedBackendAssembly assembly = releases.assembly(loopback(freePort()));

        assembly.launch(NO_RESTARTS).get(START_SECONDS, TimeUnit.SECONDS).close();

        assertEquals(EmbeddedServer.PROGRESS_BUDGET_SECONDS, assembly.progress().since(assembly.progress().nowNanos()).windowSeconds());
    }

    @Test
    void aServerWithoutTheContractOutputsIsRefusedAndStopped() throws Exception {
        System.setProperty(EmbeddedServer.NO_OUTPUTS_PROPERTY, "true");

        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> host(loopback(freePort())).start().get(START_SECONDS, TimeUnit.SECONDS));

        assertTrue(failure.getCause().getMessage().contains("Replace the modl plugin jar with a matching build"),
                failure.getCause().getMessage());
        assertEquals("true", System.getProperty(EmbeddedServer.CLOSED_PROPERTY));
    }

    @Test
    void aStartWaitsTenSecondsForThePortUnlessToldOtherwise() {
        assertEquals(TimeUnit.SECONDS.toMillis(10), EmbeddedServerHost.PORT_RELEASE_WAIT_MILLIS);
    }

    @Test
    void failsWithAClearMessageWhenThePortIsTaken() throws Exception {
        try (ServerSocket occupied = new ServerSocket(0)) {
            ExecutionException failure = assertThrows(ExecutionException.class, () -> releases.assembly(EmbeddedSettings.builder()
                    .port(occupied.getLocalPort()).build()).hostBuilder(NO_RESTARTS)
                    .portReleaseWaitMillis(PORT_WAIT_MILLIS).build().start().get(START_SECONDS, TimeUnit.SECONDS));

            assertInstanceOf(EmbeddedServerException.class, failure.getCause());
            assertTrue(failure.getCause().getMessage().contains("already in use"));
            assertFalse(System.getProperties().containsKey(EmbeddedServer.INTERNAL_KEY_PROPERTY));
        }
    }

    @Test
    void aStartCancelledWhileDownloadingNeverStartsTheServerAndFreesTheDirectory() throws Exception {
        MavenArtifact springCore = MavenArtifact.parse("org.springframework:spring-core:7.1.0");
        try (MavenRepositoryFixture repository = MavenRepositoryFixture.start()) {
            repository.publish(springCore, SPRING_JAR);
            CountDownLatch releaseDownload = repository.holdHalfway(springCore);
            releases.close();
            releases = new EmbeddedReleases(temp.resolve("downloading"), EmbeddedServerPaths.forPluginDataFolder(temp.resolve("modl")),
                    logger, builder -> builder.central(springCore, SPRING_JAR));
            releases.dropInBase();
            MavenCentralDownloader downloader = new MavenCentralDownloader(
                    new ArtifactDownloader(new Logger(new DebugLogAdapter(logger)), RetryPolicy.of(1, 0)),
                    repository.repositoryUrl(), 1);
            EmbeddedBackendAssembly assembly = releases.assembly(loopback(freePort()), Collections.<String, String>emptyMap(),
                    releases.keys(), downloader);

            CompletableFuture<EmbeddedServerHandle> cancelled = assembly.launch(NO_RESTARTS);
            assertTrue(repository.arrivalOf(springCore).await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
            cancelled.cancel(false);
            releaseDownload.countDown();

            EmbeddedServerHandle restarted = assembly.launch(NO_RESTARTS).get(START_SECONDS, TimeUnit.SECONDS);

            assertTrue(cancelled.isCancelled());
            assertEquals(1, panelStartedLines());
            restarted.close();
        }
    }

    @Test
    void aStartCancelledWhileTheServerStartsClosesTheServerOnceItIsUp() throws Exception {
        System.setProperty(EmbeddedServer.HOLD_PROPERTY, "true");
        CompletableFuture<EmbeddedServerHandle> cancelled = host(loopback(freePort())).start();
        awaitProperty(EmbeddedServer.STARTING_PROPERTY);

        cancelled.cancel(false);
        System.clearProperty(EmbeddedServer.HOLD_PROPERTY);

        awaitProperty(EmbeddedServer.CLOSED_PROPERTY);
        assertTrue(cancelled.isCancelled());
        assertEquals(0, panelStartedLines());
    }

    @Test
    void aSecondStartInTheSameJvmWaitsUntilTheCancelledFirstStartHasStopped() throws Exception {
        int port = freePort();
        System.setProperty(EmbeddedServer.HOLD_PROPERTY, "true");
        CompletableFuture<EmbeddedServerHandle> first = host(loopback(port)).start();
        awaitProperty(EmbeddedServer.STARTING_PROPERTY);
        first.cancel(false);
        System.clearProperty(EmbeddedServer.STARTING_PROPERTY);

        CompletableFuture<EmbeddedServerHandle> second = host(loopback(port)).start();
        TimeUnit.MILLISECONDS.sleep(SECOND_START_WAIT_MILLIS);

        assertFalse(second.isDone());
        assertFalse(System.getProperties().containsKey(EmbeddedServer.STARTING_PROPERTY));

        System.clearProperty(EmbeddedServer.HOLD_PROPERTY);
        EmbeddedServerHandle handle = second.get(START_SECONDS, TimeUnit.SECONDS);

        assertEquals("true", System.getProperty(EmbeddedServer.CLOSED_PROPERTY));
        assertEquals(1, panelStartedLines());
        handle.close();
    }

    @Test
    void aServerThatFailsToStartFreesTheDirectoryForTheNextStart() throws Exception {
        int port = freePort();
        System.setProperty(EmbeddedServer.FAIL_PROPERTY, "true");

        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> host(loopback(port)).start().get(START_SECONDS, TimeUnit.SECONDS));
        System.clearProperty(EmbeddedServer.FAIL_PROPERTY);

        assertTrue(failure.getCause().getMessage().contains("fake server start failure"), failure.getCause().getMessage());
        host(loopback(port)).start().get(START_SECONDS, TimeUnit.SECONDS).close();
        assertEquals(1, panelStartedLines());
    }

    private EmbeddedServerHost host(EmbeddedSettings settings) {
        return releases.assembly(settings).host(NO_RESTARTS);
    }

    private long panelStartedLines() {
        return logger.infos().stream().filter(line -> line.startsWith("The built-in panel is listening on port")).count();
    }

    private static EmbeddedSettings loopback(int port) {
        return EmbeddedSettings.builder().port(port).bindAddress("127.0.0.1").build();
    }

    private static void awaitProperty(String name) throws InterruptedException {
        await(() -> System.getProperties().containsKey(name));
        assertTrue(System.getProperties().containsKey(name), name);
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) TimeUnit.MILLISECONDS.sleep(10);
    }

    static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
