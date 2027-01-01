package gg.modl.minecraft.core.boot;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpServer;
import gg.modl.minecraft.api.http.request.StartupRequest;
import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.connection.DetectedForwarding;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.connection.config.ConnectionConfig;
import gg.modl.minecraft.core.connection.config.ConnectionConfigException;
import gg.modl.minecraft.core.connection.config.ConnectionConfigLoader;
import gg.modl.minecraft.core.embedded.EmbeddedServerException;
import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.login.LoginCheck;
import gg.modl.minecraft.core.login.LoginVerdict;
import gg.modl.minecraft.core.packet.PacketEventsRequirement;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.selfupdate.UpdateSite;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.RecordingSelfUpdate;
import gg.modl.minecraft.core.support.TempConfigs;
import gg.modl.minecraft.core.support.TestUpdateSite;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.version.ReleaseVersion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static java.util.Collections.singletonList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PluginLifecycleTest {
    private static final long WAIT_SECONDS = 45;
    private static final StartupRequest REQUEST = new StartupRequest(PluginInfo.VERSION, "SPIGOT", "1.21.11", 20);
    private static final String STARTUP_JSON = "{\"panelUrl\":\"https://panel.example.test\",\"serverInstanceId\":\"srv-1\","
            + "\"modlVersion\":\"" + PluginInfo.VERSION + "\"}";
    private static final String INCOMPATIBLE_STARTUP_JSON = "{\"panelUrl\":\"https://panel.example.test\","
            + "\"serverInstanceId\":\"srv-1\",\"modlVersion\":\"9.0.0\"}";
    private static final long TEST_MISMATCH_RETRY_MILLIS = 50;
    private static final LoginAttempt ATTEMPT =
            new LoginAttempt(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"), "modltester", "127.0.0.1", null);
    private static final LoginCheck ADMITTING_CHECK = admittingCheck();

    @TempDir
    Path dataFolder;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final RecordingSelfUpdate selfUpdate = new RecordingSelfUpdate();
    private final FakeHost host = new FakeHost();
    private final AtomicInteger failuresBeforeSuccess = new AtomicInteger();
    private final AtomicInteger startupRequests = new AtomicInteger();
    private final List<Optional<String>> instanceIdsNamed = new CopyOnWriteArrayList<>();
    private volatile String startupJson = STARTUP_JSON;
    private volatile String acceptedKey = "modl_key";
    private volatile String keyOnDisk = "modl_key";
    private HttpServer backend;
    private PluginLifecycle lifecycle;

    @BeforeEach
    void startBackend() throws IOException {
        backend = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        backend.createContext("/v2/minecraft/startup", exchange -> {
            instanceIdsNamed.add(instanceIdNamedBy(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            startupRequests.incrementAndGet();
            if (!acceptedKey.equals(exchange.getRequestHeaders().getFirst("X-API-Key"))) {
                byte[] rejected = "{\"message\":\"A valid API key is required\",\"code\":\"UNAUTHENTICATED\"}"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(401, rejected.length);
                try (OutputStream output = exchange.getResponseBody()) {
                    output.write(rejected);
                }
                return;
            }
            boolean fail = failuresBeforeSuccess.getAndDecrement() > 0;
            byte[] body = (fail ? "{\"error\":\"unavailable\"}" : startupJson).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(fail ? 503 : 200, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        backend.start();
    }

    @AfterEach
    void stopEverything() {
        if (lifecycle != null) lifecycle.shutdown();
        backend.stop(0);
    }

    @Test
    void preparesTheCoreDuringEnableThenConnectsItOnTheMainThreadOnceTheServerAnswers() throws Exception {
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(this::reachableSource);

        lifecycle.enable(REQUEST, bootstrap);

        assertEquals(singletonList(CoreState.STARTING), bootstrap.statesWhenPrepared);
        awaitCoreStart(bootstrap);
        PanelUrl panelUrl = PanelUrl.unresolved();
        bootstrap.sessions.get(0).resolvePanelUrl(panelUrl);
        assertEquals("https://panel.example.test", panelUrl.get());
        assertEquals("srv-1", bootstrap.sessions.get(0).serverInstanceId());
        assertEquals(CoreState.RUNNING, lifecycle.availability().state());
        assertTrue(loginVerdict().isAdmitted());
        assertEquals(1, host.mainThreadTasks.get());
        assertEquals(1, bootstrap.preparations.get());
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    @Test
    void aRefusalOnTheRunningSessionsConnectionsMakesTheCoreIncompatible() throws Exception {
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(this::reachableSource);
        lifecycle.enable(REQUEST, bootstrap);
        awaitCoreStart(bootstrap);
        startupJson = INCOMPATIBLE_STARTUP_JSON;

        BackendConnections connections = bootstrap.sessions.get(0).getConnections();
        connections.report(connections.mismatchWith("9.0.0"));

        assertEquals(CoreState.INCOMPATIBLE, lifecycle.availability().state());
        assertFalse(loginVerdict().isAdmitted());
    }

    @Test
    void anIncompatibleCoreRunsAgainOnceTheServerAcceptsThePlugin() throws Exception {
        RecordingBootstrap bootstrap = incompatibleCore(this::reachableSource);
        BackendConnections connections = bootstrap.sessions.get(0).getConnections();
        AtomicInteger accepted = new AtomicInteger();
        connections.onKeyAccepted(accepted::incrementAndGet);

        startupJson = STARTUP_JSON;

        awaitState(CoreState.RUNNING);
        PluginLifecycle running = lifecycle;
        synchronized (running) {
            assertTrue(loginVerdict().isAdmitted());
            assertEquals(1, accepted.get());
        }
        assertEquals(1, Collections.frequency(logger.infos(), "The modl server accepts this plugin again."));
        assertEquals(1, bootstrap.sessions.size());
        assertEquals(1, notRunningBlocks());
    }

    @Test
    void aCoreThatReconnectsNamesTheInstanceItRunsAs() throws Exception {
        incompatibleCore(this::reachableSource);
        startupJson = STARTUP_JSON;
        awaitState(CoreState.RUNNING);

        List<Optional<String>> named = List.copyOf(instanceIdsNamed);
        assertEquals(Optional.empty(), named.get(0));
        List<Optional<String>> namedByReconnects = named.subList(1, named.size());
        assertFalse(namedByReconnects.isEmpty());
        assertEquals(Collections.nCopies(namedByReconnects.size(), Optional.of("srv-1")), namedByReconnects);
    }

    @Test
    void aLostConnectionKeepsAnIncompatibleCoreIncompatible() throws Exception {
        incompatibleCore(this::reachableSource);

        failuresBeforeSuccess.set(Integer.MAX_VALUE);
        awaitWarningStartingWith("Failed to connect to the modl server at " + endpoint().baseUrl());

        assertEquals(CoreState.INCOMPATIBLE, lifecycle.availability().state());
        assertTrue(loginVerdict().refusalText().legacyText().contains("being updated"), loginVerdict().refusalText().legacyText());
        assertEquals(1, notRunningBlocks());
    }

    @Test
    void anIncompatibleCoreWhoseKeyIsRejectedNamesTheKeyAndRunsWithTheOneFromConnectionYml() throws Exception {
        RecordingBootstrap bootstrap = incompatibleCore(this::configuredKeySource);
        BackendConnections connections = bootstrap.sessions.get(0).getConnections();

        acceptedKey = "renewed_key";

        awaitState(CoreState.KEY_REJECTED);
        assertTrue(loginVerdict().refusalText().legacyText().contains("Connection to panel failed"), loginVerdict().refusalText().legacyText());
        awaitWarning("The modl server at " + connections.baseUrl() + " rejected the API key, retrying in 0s. "
                + "Check remote.api-key.");

        startupJson = STARTUP_JSON;
        keyOnDisk = "renewed_key";

        awaitState(CoreState.RUNNING);
        assertEquals("renewed_key", connections.requestHeaders().get("X-API-Key"));
        assertFalse(logger.infos().contains("The modl server accepts this plugin again."), logger.infos().toString());
    }

    @Test
    void aRefusalWhileTheResumeWaitsForTheMainThreadLeavesNoConnectorBehind() throws Exception {
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(this::reachableSource);
        lifecycle.enable(REQUEST, bootstrap);
        awaitCoreStart(bootstrap);
        BackendConnections connections = bootstrap.sessions.get(0).getConnections();
        host.holdsMainThreadTasks = true;
        connections.report(connections.mismatchWith("9.0.0"));
        await(() -> host.heldTasks.size() == 1);
        startupJson = INCOMPATIBLE_STARTUP_JSON;
        int requestsBeforeTheSecondRefusal = startupRequests.get();

        connections.report(connections.mismatchWith("9.0.0"));
        await(() -> startupRequests.get() > requestsBeforeTheSecondRefusal);
        TimeUnit.MILLISECONDS.sleep(TEST_MISMATCH_RETRY_MILLIS / 2);
        host.heldTasks.remove().run();

        assertEquals(CoreState.RUNNING, lifecycle.availability().state());
        TimeUnit.MILLISECONDS.sleep(TEST_MISMATCH_RETRY_MILLIS);
        int requestsAfterTheResume = startupRequests.get();
        TimeUnit.MILLISECONDS.sleep(6 * TEST_MISMATCH_RETRY_MILLIS);
        assertEquals(requestsAfterTheResume, startupRequests.get());
    }

    @Test
    void anIncompatibleCoreThatIsShutDownAsksNoMore() throws Exception {
        incompatibleCore(this::reachableSource);

        lifecycle.shutdown();
        TimeUnit.MILLISECONDS.sleep(2 * TEST_MISMATCH_RETRY_MILLIS);
        int requestsAfterTheShutdown = startupRequests.get();
        TimeUnit.MILLISECONDS.sleep(6 * TEST_MISMATCH_RETRY_MILLIS);

        assertEquals(requestsAfterTheShutdown, startupRequests.get());
    }

    private RecordingBootstrap incompatibleCore(Supplier<BackendSource> source) throws Exception {
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(source);
        lifecycle.enable(REQUEST, bootstrap);
        awaitCoreStart(bootstrap);
        startupJson = INCOMPATIBLE_STARTUP_JSON;
        int requestsWhileRunning = startupRequests.get();
        BackendConnections connections = bootstrap.sessions.get(0).getConnections();
        connections.report(connections.mismatchWith("9.0.0"));
        await(() -> startupRequests.get() >= requestsWhileRunning + 2);
        assertEquals(CoreState.INCOMPATIBLE, lifecycle.availability().state());
        return bootstrap;
    }

    private long notRunningBlocks() {
        return logger.severes().stream().filter(line -> line.startsWith("modl is not running: ")).count();
    }

    @Test
    void aKeyRejectedWhileRunningRefusesLoginsAndReconnectsWithTheKeyFromConnectionYml() throws Exception {
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(this::configuredKeySource);
        lifecycle.enable(REQUEST, bootstrap);
        awaitCoreStart(bootstrap);
        BackendConnections connections = bootstrap.sessions.get(0).getConnections();
        AtomicInteger accepted = new AtomicInteger();
        connections.onKeyAccepted(accepted::incrementAndGet);

        acceptedKey = "renewed_key";
        connections.reportKeyRejected();

        awaitWarning("The modl server at " + connections.baseUrl() + " rejected the API key, retrying in 0s. "
                + "Check remote.api-key.");
        assertEquals(CoreState.KEY_REJECTED, lifecycle.availability().state());
        assertEquals("api_errors.connection_failed", lifecycle.availability().state().refusalMessageKey());
        assertFalse(loginVerdict().isAdmitted());
        assertTrue(loginVerdict().refusalText().legacyText().contains("Connection to panel failed"), loginVerdict().refusalText().legacyText());

        keyOnDisk = "renewed_key";

        awaitState(CoreState.RUNNING);
        PluginLifecycle running = lifecycle;
        synchronized (running) {
            assertTrue(loginVerdict().isAdmitted());
            assertEquals(1, accepted.get());
        }
        assertEquals("renewed_key", connections.requestHeaders().get("X-API-Key"));
        assertEquals(1, bootstrap.sessions.size());
        assertTrue(logger.infos().contains("Connected to the modl server at " + connections.baseUrl() + "."),
                logger.infos().toString());
        assertTrue(logger.severes().isEmpty(), logger.severes().toString());
    }

    @Test
    void aRejectionThatTheConfiguredKeyPassesAtOnceResumesWithoutAConsoleLine() throws Exception {
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(this::configuredKeySource);
        lifecycle.enable(REQUEST, bootstrap);
        awaitCoreStart(bootstrap);
        BackendConnections connections = bootstrap.sessions.get(0).getConnections();
        int requestsWhileRunning = startupRequests.get();

        connections.reportKeyRejected();
        awaitState(CoreState.RUNNING);
        connections.reportKeyRejected();
        awaitState(CoreState.RUNNING);

        PluginLifecycle running = lifecycle;
        synchronized (running) {
            assertTrue(loginVerdict().isAdmitted());
        }
        assertEquals(requestsWhileRunning + 2, startupRequests.get());
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
        assertEquals(1, bootstrap.sessions.size());
    }

    @Test
    void aKeyRejectedAtStartupConnectsOnceConnectionYmlHasTheAcceptedKey() throws Exception {
        acceptedKey = "renewed_key";
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(this::configuredKeySource);

        lifecycle.enable(REQUEST, bootstrap);

        awaitWarning("The modl server at " + endpoint().baseUrl()
                + " rejected the API key, retrying in 0s. Check remote.api-key.");
        assertTrue(bootstrap.sessions.isEmpty());

        keyOnDisk = "renewed_key";

        awaitCoreStart(bootstrap);
        assertEquals(CoreState.RUNNING, lifecycle.availability().state());
        assertEquals("renewed_key", bootstrap.sessions.get(0).getConnections().requestHeaders().get("X-API-Key"));
    }

    @Test
    void aStartupRefusalRefusesCommandsAndLoginsAsIncompatibleUntilTheServerAcceptsThePlugin() throws Exception {
        startupJson = INCOMPATIBLE_STARTUP_JSON;
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(this::reachableSource);

        lifecycle.enable(REQUEST, bootstrap);

        awaitState(CoreState.INCOMPATIBLE);
        assertEquals("api_errors.version_mismatch", lifecycle.availability().state().refusalMessageKey());
        assertFalse(loginVerdict().isAdmitted());
        assertTrue(loginVerdict().refusalText().legacyText().contains("being updated"), loginVerdict().refusalText().legacyText());
        assertTrue(bootstrap.sessions.isEmpty());

        startupJson = STARTUP_JSON;

        awaitCoreStart(bootstrap);
        assertEquals(CoreState.RUNNING, lifecycle.availability().state());
        assertTrue(loginVerdict().isAdmitted());
    }

    @Test
    void anUnreachableServerAfterAStartupRefusalReturnsToStarting() throws Exception {
        startupJson = INCOMPATIBLE_STARTUP_JSON;
        lifecycle = remoteLifecycle(this::reachableSource);
        lifecycle.enable(REQUEST, new RecordingBootstrap());
        awaitState(CoreState.INCOMPATIBLE);

        failuresBeforeSuccess.set(Integer.MAX_VALUE);

        awaitState(CoreState.STARTING);
        assertFalse(loginVerdict().isAdmitted());
        assertTrue(loginVerdict().refusalText().legacyText().contains("Connection to panel failed"), loginVerdict().refusalText().legacyText());
    }

    @Test
    void theUpdaterLearnsHowEveryStartWentAndStopsAfterTheCore() throws Exception {
        failuresBeforeSuccess.set(1);
        List<String> order = new CopyOnWriteArrayList<>();
        RecordingBootstrap bootstrap = RecordingBootstrap.stoppingWith(() -> order.addAll(selfUpdate.steps()));
        lifecycle = remoteLifecycle(this::reachableSource);
        lifecycle.enable(REQUEST, bootstrap);
        awaitCoreStart(bootstrap);

        lifecycle.shutdown();

        assertEquals(List.of(RecordingSelfUpdate.BEGIN, RecordingSelfUpdate.CONFIGURED, RecordingSelfUpdate.UNREACHABLE,
                RecordingSelfUpdate.CONNECTED), order);
        assertEquals(RecordingSelfUpdate.SHUT_DOWN, selfUpdate.steps().get(selfUpdate.steps().size() - 1));
        assertTrue(selfUpdate.failures().isEmpty(), selfUpdate.failures().toString());
    }

    @Test
    void anIncompatiblePluginNamesItsOwnUpdateOnceItIsReady() throws Exception {
        startupJson = INCOMPATIBLE_STARTUP_JSON;
        lifecycle = remoteLifecycle(this::reachableSource);
        lifecycle.enable(REQUEST, new RecordingBootstrap());
        awaitState(CoreState.INCOMPATIBLE);
        assertEquals(1, notRunningBlocks());

        PluginUpdateReport ready = PluginUpdateReport.of(PluginUpdateStatus.RESTART, ReleaseVersion.parse("9.0.0"));
        selfUpdate.reports(ready, "modl 9.0.0 is ready.");
        selfUpdate.reports(ready, "modl 9.0.0 is ready.");

        awaitSevere("modl 9.0.0 is ready.");
        assertEquals(2, notRunningBlocks());
        assertTrue(selfUpdate.steps().contains(RecordingSelfUpdate.REFUSED));
    }

    @Test
    void aPluginThatMustReturnToItsPreviousVersionLoadsNothingElse() throws IOException {
        writeRemoteConfig();
        AtomicBoolean loaded = new AtomicBoolean();
        selfUpdate.returnsAtOnce(StartupFailure.of("modl 3.1.0 stopped 3 times before it was ready.", "Restart this server."));
        lifecycle = new PluginLifecycle(host, loader(), config -> reachableSource(), failures -> 0, TEST_MISMATCH_RETRY_MILLIS, selfUpdate);

        assertNull(lifecycle.load(() -> loaded.set(true)));
        lifecycle.enable(REQUEST, new RecordingBootstrap());

        assertFalse(loaded.get());
        assertTrue(logger.severes().contains("modl is not running: modl 3.1.0 stopped 3 times before it was ready."), logger.severes().toString());
        assertFalse(selfUpdate.steps().contains(RecordingSelfUpdate.CONFIGURED));
        assertEquals(CoreState.UNAVAILABLE, lifecycle.availability().state());
    }

    @Test
    void theUpdaterLearnsWhetherTheHostOrThisVersionCausedAFailedStart() throws Exception {
        assertFalse(failureOf(RecordingBootstrap.failingToConnect(new IllegalStateException("broken listener")), () -> { }).isCausedByTheHost());
        assertFalse(failureOf(new RecordingBootstrap(), () -> {
            throw new IllegalStateException("a library is broken");
        }).isCausedByTheHost());
        assertTrue(failureOf(new RecordingBootstrap(), () -> {
            throw new UncheckedIOException(new IOException("repo1.maven.org does not answer"));
        }).isCausedByTheHost());
        assertTrue(failureOf(new RecordingBootstrap(), () -> {
            throw new ConnectionConfigException("connection.yml: mode must be one of embedded, remote");
        }).isCausedByTheHost());
        host.unmetRequirement = PacketEventsRequirement.unmetBy(null);
        assertTrue(failureOf(new RecordingBootstrap(), () -> { }).isCausedByTheHost());
    }

    private StartupFailure failureOf(RecordingBootstrap bootstrap, Runnable prerequisites) throws Exception {
        writeRemoteConfig();
        selfUpdate.failures().clear();
        lifecycle = new PluginLifecycle(host, loader(), config -> reachableSource(), failures -> 0, TEST_MISMATCH_RETRY_MILLIS, selfUpdate);
        lifecycle.load(prerequisites);
        lifecycle.enable(REQUEST, bootstrap);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (selfUpdate.failures().isEmpty() && System.nanoTime() < deadline) Thread.sleep(5);
        lifecycle.shutdown();
        assertEquals(1, selfUpdate.failures().size());
        return selfUpdate.failures().get(0);
    }

    @Test
    void shutdownStopsTheCoreWithoutHoldingTheLifecycleLock() throws Exception {
        AtomicBoolean answeredWhileStopping = new AtomicBoolean();
        RecordingBootstrap bootstrap = RecordingBootstrap.stoppingWith(
                () -> answeredWhileStopping.set(lifecycleAnswersFromAnotherThread()));
        lifecycle = remoteLifecycle(this::reachableSource);
        lifecycle.enable(REQUEST, bootstrap);
        awaitCoreStart(bootstrap);

        lifecycle.shutdown();

        assertTrue(answeredWhileStopping.get());
        assertEquals(1, bootstrap.stops.get());
        assertEquals(CoreState.UNAVAILABLE, lifecycle.availability().state());
    }

    private boolean lifecycleAnswersFromAnotherThread() {
        PluginLifecycle stopping = lifecycle;
        CountDownLatch answered = new CountDownLatch(1);
        Thread caller = new Thread(() -> {
            stopping.config();
            answered.countDown();
        }, "modl-lifecycle-caller");
        caller.setDaemon(true);
        caller.start();
        try {
            return answered.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void awaitState(CoreState expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (lifecycle.availability().state() != expected && System.nanoTime() < deadline) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
        assertEquals(expected, lifecycle.availability().state());
    }

    @Test
    void theCoreIsPreparedOnlyOnceEvenWhenEnableRunsAgain() throws Exception {
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(this::reachableSource);

        lifecycle.enable(REQUEST, bootstrap);
        awaitCoreStart(bootstrap);
        lifecycle.enable(REQUEST, bootstrap);

        assertEquals(1, bootstrap.preparations.get());
        assertEquals(1, bootstrap.sessions.size());
    }

    @Test
    void deniesLoginsWhileRetryingThenStartsTheCoreLate() throws Exception {
        failuresBeforeSuccess.set(2);
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(this::reachableSource);

        lifecycle.enable(REQUEST, bootstrap);
        assertFalse(loginVerdict().isAdmitted());
        assertTrue(loginVerdict().refusalText().legacyText().contains("Connection to panel failed"));

        assertEquals(1, bootstrap.preparations.get());
        awaitCoreStart(bootstrap);
        assertTrue(lifecycle.availability().state().isRunning());
        assertTrue(host.mainThreadTasks.get() >= 1);
        assertEquals(3, startupRequests.get());
    }

    @Test
    void aShutdownWhileWaitingNeverStartsTheCore() throws Exception {
        failuresBeforeSuccess.set(Integer.MAX_VALUE);
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(this::reachableSource);

        lifecycle.enable(REQUEST, bootstrap);
        lifecycle.shutdown();
        failuresBeforeSuccess.set(0);
        TimeUnit.MILLISECONDS.sleep(300);

        assertTrue(bootstrap.sessions.isEmpty());
        assertEquals(CoreState.UNAVAILABLE, lifecycle.availability().state());
        assertEquals(1, bootstrap.stops.get());
    }

    @Test
    void enableReturnsWhileTheEmbeddedServerStartsAndTheCoreStartsLateOnceItIsReady() throws Exception {
        CompletableFuture<BackendEndpoint> starting = new CompletableFuture<>();
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(() -> new FakeSource(starting));

        lifecycle.enable(REQUEST, bootstrap);

        assertFalse(loginVerdict().isAdmitted());
        assertTrue(loginVerdict().refusalText().legacyText().contains("Connection to panel failed"));
        assertTrue(bootstrap.sessions.isEmpty());
        assertEquals(1, bootstrap.preparations.get());
        assertEquals(CoreState.STARTING, lifecycle.availability().state());
        assertEquals(0, startupRequests.get());

        starting.complete(endpoint());

        awaitCoreStart(bootstrap);
        assertTrue(lifecycle.availability().state().isRunning());
        assertTrue(loginVerdict().isAdmitted());
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
        assertFalse(logger.infos().stream().anyMatch(line -> line.startsWith("Connected to the modl server")), logger.infos().toString());
    }

    @Test
    void anEmbeddedServerThatFailsWhileStartingFailsClosedWithItsReason() throws Exception {
        CompletableFuture<BackendEndpoint> starting = new CompletableFuture<>();
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(() -> new FakeSource(starting));
        lifecycle.enable(REQUEST, bootstrap);

        starting.completeExceptionally(new EmbeddedServerException("The built-in panel made no startup progress for 180 seconds."));

        awaitSevere("modl is not running: The built-in panel made no startup progress for 180 seconds.");
        assertTrue(logger.severes().stream().anyMatch(line -> line.startsWith("Fix the problem and restart the server")));
        assertTrue(loginVerdict().refusalText().legacyText().contains("not running"));
        assertTrue(bootstrap.sessions.isEmpty());
        assertEquals(CoreState.UNAVAILABLE, lifecycle.availability().state());
        assertEquals(1, bootstrap.preparations.get());
        assertEquals(0, bootstrap.stops.get());
    }

    @Test
    void shuttingDownWhileTheEmbeddedServerStartsReturnsAtOnceAndNeverStartsTheCore() throws Exception {
        CompletableFuture<BackendEndpoint> starting = new CompletableFuture<>();
        AtomicInteger backendShutdowns = new AtomicInteger();
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(() -> new FakeSource(starting, backendShutdowns::incrementAndGet));
        lifecycle.enable(REQUEST, bootstrap);

        long shutdownStarted = System.nanoTime();
        lifecycle.shutdown();

        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - shutdownStarted) < 1000);
        assertEquals(1, backendShutdowns.get());
        assertTrue(starting.isCancelled());
        TimeUnit.MILLISECONDS.sleep(300);
        assertTrue(bootstrap.sessions.isEmpty());
        assertFalse(lifecycle.availability().state().isRunning());
        assertTrue(logger.severes().isEmpty(), logger.severes().toString());
    }

    @Test
    void aReloadDuringAnUnfinishedStartLetsTheNextLifecycleStartNormally() throws Exception {
        CompletableFuture<BackendEndpoint> abandoned = new CompletableFuture<>();
        RecordingBootstrap first = new RecordingBootstrap();
        lifecycle = remoteLifecycle(() -> new FakeSource(abandoned));
        lifecycle.enable(REQUEST, first);
        lifecycle.shutdown();

        CompletableFuture<BackendEndpoint> restarted = new CompletableFuture<>();
        RecordingBootstrap second = new RecordingBootstrap();
        lifecycle = remoteLifecycle(() -> new FakeSource(restarted));
        lifecycle.enable(REQUEST, second);
        restarted.complete(endpoint());

        awaitCoreStart(second);
        assertTrue(first.sessions.isEmpty());
        assertTrue(lifecycle.availability().state().isRunning());
    }

    @Test
    void anInvalidConnectionConfigFailsClosed() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME), "mode: remote", "remote:", "  api-key: \"\"");
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = new PluginLifecycle(host, loader(), config -> reachableSource(), failures -> 0);

        lifecycle.enable(REQUEST, bootstrap);

        assertTrue(bootstrap.sessions.isEmpty());
        assertFalse(loginVerdict().isAdmitted());
        assertTrue(loginVerdict().refusalText().legacyText().contains("not running"));
        assertTrue(logger.severes().stream().anyMatch(line -> line.contains("modl is not running: connection.yml: remote.api-key")));
        assertTrue(logger.severes().stream().anyMatch(line -> line.contains("Players cannot join")));
    }

    @Test
    void aLoadFailurePreparesTheCommandsAsUnavailableAndNamesTheReasonOnce() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME), "mode: foo");
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = new PluginLifecycle(host, loader(), config -> reachableSource(), failures -> 0);

        assertNull(lifecycle.load(() -> { }));
        assertTrue(logger.severes().isEmpty(), logger.severes().toString());
        lifecycle.enable(REQUEST, bootstrap);

        assertEquals(singletonList(CoreState.UNAVAILABLE), bootstrap.statesWhenPrepared);
        assertEquals(CoreState.UNAVAILABLE, lifecycle.availability().state());
        assertEquals(0, startupRequests.get());
        assertTrue(bootstrap.sessions.isEmpty());
        assertEquals(1, logger.severes().stream().filter(line -> line.contains("mode must be one of")).count(),
                logger.severes().toString());
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());

        lifecycle.shutdown();

        assertEquals(1, bootstrap.stops.get());
    }

    @Test
    void commandsThatFailToPrepareAfterALoadFailureKeepTheLoadReason() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME), "mode: foo");
        RecordingBootstrap bootstrap = RecordingBootstrap.failingToPrepare(new IllegalStateException("broken command"));
        lifecycle = new PluginLifecycle(host, loader(), config -> reachableSource(), failures -> 0);

        lifecycle.enable(REQUEST, bootstrap);

        assertEquals(CoreState.UNAVAILABLE, lifecycle.availability().state());
        assertFalse(loginVerdict().isAdmitted());
        assertEquals(1, bootstrap.stops.get());
        assertTrue(logger.warnings().stream().anyMatch(line -> line.startsWith("modl could not register its commands")),
                logger.warnings().toString());
        assertTrue(logger.severes().stream().anyMatch(line -> line.startsWith("modl is not running: connection.yml: mode")),
                logger.severes().toString());
        assertFalse(logger.severes().stream().anyMatch(line -> line.contains("broken command")), logger.severes().toString());

        lifecycle.shutdown();

        assertEquals(1, bootstrap.stops.get());
    }

    @Test
    void anUnmetHostRequirementFailsClosedBeforeTheBackendStarts() throws IOException {
        writeRemoteConfig();
        host.unmetRequirement = PacketEventsRequirement.unmetBy(null);
        AtomicInteger sourcesCreated = new AtomicInteger();
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = new PluginLifecycle(host, loader(), config -> {
            sourcesCreated.incrementAndGet();
            return reachableSource();
        }, failures -> 0);

        assertNull(lifecycle.load(() -> { }));
        lifecycle.enable(REQUEST, bootstrap);

        assertEquals(0, sourcesCreated.get());
        assertEquals(0, startupRequests.get());
        assertEquals(singletonList(CoreState.UNAVAILABLE), bootstrap.statesWhenPrepared);
        assertTrue(bootstrap.sessions.isEmpty());
        assertFalse(loginVerdict().isAdmitted());
        assertTrue(loginVerdict().refusalText().legacyText().contains("PacketEvents 2.15.1 or newer"));
        assertTrue(logger.severes().stream().anyMatch(line ->
                line.equals("modl is not running: PacketEvents is not installed, but modl needs PacketEvents 2.15.1 or newer.")));
        assertTrue(logger.severes().stream().anyMatch(line ->
                line.equals("Install PacketEvents 2.15.1 or newer and restart the server.")));
        assertFalse(lifecycle.availability().state().isRunning());
    }

    @Test
    void anEmbeddedStartFailureFailsClosedLikeRemoteMode() throws IOException {
        writeRemoteConfig();
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = new PluginLifecycle(host, loader(), config -> FakeSource.failed(
                "Port 8080 is already in use, so the built-in panel cannot start."), failures -> 0);

        lifecycle.enable(REQUEST, bootstrap);

        assertTrue(bootstrap.sessions.isEmpty());
        assertFalse(loginVerdict().isAdmitted());
        assertTrue(logger.severes().stream().anyMatch(line -> line.contains("Port 8080 is already in use")));
    }

    @Test
    void aCoreThatFailsToConnectStaysPreparedAsUnavailableUntilShutdown() throws Exception {
        lifecycle = remoteLifecycle(this::reachableSource);
        RecordingBootstrap bootstrap = RecordingBootstrap.failingToConnect(new IllegalStateException("broken listener"));

        lifecycle.enable(REQUEST, bootstrap);

        awaitSevere("modl is not running: modl failed to start (broken listener).");
        assertFalse(loginVerdict().isAdmitted());
        assertEquals(CoreState.UNAVAILABLE, lifecycle.availability().state());
        assertEquals(0, bootstrap.stops.get());

        lifecycle.shutdown();

        assertEquals(1, bootstrap.stops.get());
    }

    @Test
    void aCoreThatFailsToPrepareIsStoppedAndFailsClosedDuringEnable() throws IOException {
        lifecycle = remoteLifecycle(this::reachableSource);
        RecordingBootstrap bootstrap = RecordingBootstrap.failingToPrepare(new IllegalStateException("broken command"));

        lifecycle.enable(REQUEST, bootstrap);

        assertFalse(loginVerdict().isAdmitted());
        assertEquals(CoreState.UNAVAILABLE, lifecycle.availability().state());
        assertEquals(1, bootstrap.stops.get());
        assertEquals(0, startupRequests.get());
        assertTrue(logger.severes().contains("modl is not running: modl failed to start (broken command)."),
                logger.severes().toString());

        lifecycle.shutdown();

        assertEquals(1, bootstrap.stops.get());
    }

    @Test
    void aMissingRuntimeClassFailsClosedInsteadOfEscaping() throws Exception {
        lifecycle = remoteLifecycle(this::reachableSource);

        lifecycle.enable(REQUEST,
                RecordingBootstrap.failingToConnect(new NoClassDefFoundError("net/kyori/adventure/text/Component")));

        awaitSevere("modl is not running: modl failed to start (NoClassDefFoundError: net/kyori/adventure/text/Component).");
        assertFalse(loginVerdict().isAdmitted());
    }

    @Test
    void aFailingPrerequisiteFailsClosed() throws IOException {
        writeRemoteConfig();
        lifecycle = new PluginLifecycle(host, loader(), config -> reachableSource(), failures -> 0);
        RecordingBootstrap bootstrap = new RecordingBootstrap();

        assertNull(lifecycle.load(() -> {
            throw new IllegalStateException("libraries could not be downloaded");
        }));
        lifecycle.enable(REQUEST, bootstrap);

        assertEquals(0, bootstrap.preparations.get());
        assertFalse(loginVerdict().isAdmitted());
        assertTrue(logger.severes().stream().anyMatch(line -> line.contains("libraries could not be downloaded")));
    }

    @Test
    void anUnmetPrerequisiteFailsClosedWithItsOwnReasonAndRemedy() throws IOException {
        writeRemoteConfig();
        lifecycle = new PluginLifecycle(host, loader(), config -> reachableSource(), failures -> 0);
        RecordingBootstrap bootstrap = new RecordingBootstrap();

        assertNull(lifecycle.load(() -> {
            throw new UnmetPrerequisiteException(StartupFailure.of("The loader cannot add libraries.", "Update the loader."));
        }));
        lifecycle.enable(REQUEST, bootstrap);

        assertEquals(0, bootstrap.preparations.get());
        assertFalse(loginVerdict().isAdmitted());
        assertTrue(logger.severes().stream().anyMatch(line -> line.equals("modl is not running: The loader cannot add libraries.")));
        assertTrue(logger.severes().contains("Update the loader."));
        assertTrue(logger.warnings().stream().noneMatch(line -> line.contains("modl failed to load")));
    }

    @Test
    void aMalformedLocaleOverrideStillDeniesLogins() throws IOException {
        Files.createDirectories(dataFolder.resolve("locale"));
        TempConfigs.write(dataFolder.resolve("locale").resolve("en_US.yml"), "api_errors: [unclosed", "  : : :");
        failuresBeforeSuccess.set(Integer.MAX_VALUE);
        lifecycle = remoteLifecycle(this::reachableSource);

        lifecycle.enable(REQUEST, new RecordingBootstrap());
        assertFalse(loginVerdict().isAdmitted());
        assertTrue(loginVerdict().refusalText().legacyText().contains("Connection to panel failed"));
    }

    @Test
    void shutdownStopsTheCoreBeforeTheBackend() throws Exception {
        List<String> order = new CopyOnWriteArrayList<>();
        FakeSource source = new FakeSource(CompletableFuture.completedFuture(endpoint()), () -> order.add("backend"));
        lifecycle = remoteLifecycle(() -> source);
        RecordingBootstrap bootstrap = RecordingBootstrap.stoppingWith(() -> order.add("core"));

        lifecycle.enable(REQUEST, bootstrap);
        awaitCoreStart(bootstrap);
        lifecycle.shutdown();

        assertEquals(2, order.size());
        assertEquals("core", order.get(0));
        assertEquals("backend", order.get(1));
    }

    @Test
    void aPanelRestartRefusesLoginsUntilThePanelIsBackAndAFailedRestartFailsClosed() throws Exception {
        FakeSource source = new FakeSource(CompletableFuture.completedFuture(endpoint()));
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(() -> source);
        lifecycle.enable(REQUEST, bootstrap);
        awaitCoreStart(bootstrap);

        source.availability.restarting();
        assertEquals(CoreState.STARTING, lifecycle.availability().state());
        assertFalse(loginVerdict().isAdmitted());

        source.availability.restarted(endpoint());
        assertEquals(CoreState.RUNNING, lifecycle.availability().state());
        assertTrue(loginVerdict().isAdmitted());
        assertTrue(logger.infos().contains("The built-in panel restarted. Players can join again."), logger.infos().toString());

        source.availability.restarting();
        source.availability.restartFailed(StartupFailure.of("The built-in panel did not start again for the update (boom).",
                "Restart the Minecraft server to finish or roll back the update."));
        assertEquals(CoreState.UNAVAILABLE, lifecycle.availability().state());
        assertFalse(loginVerdict().isAdmitted());
        awaitSevere("modl is not running: The built-in panel did not start again for the update (boom).");
        awaitSevere("Restart the Minecraft server to finish or roll back the update.");
        assertEquals(1, bootstrap.preparations.get());
    }

    @Test
    void aRestartBeforeTheCoreFirstConnectedLeavesTheStartAlone() throws Exception {
        CompletableFuture<BackendEndpoint> starting = new CompletableFuture<>();
        FakeSource source = new FakeSource(starting);
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(() -> source);
        lifecycle.enable(REQUEST, bootstrap);

        source.availability.restarting();
        source.availability.restarted(endpoint());
        starting.complete(endpoint());
        awaitCoreStart(bootstrap);

        assertEquals(CoreState.RUNNING, lifecycle.availability().state());
    }

    @Test
    void aPanelThatComesBackAfterAFailedRestartStartsACoreThatNeverConnected() throws Exception {
        failuresBeforeSuccess.set(Integer.MAX_VALUE);
        FakeSource source = new FakeSource(CompletableFuture.completedFuture(endpoint()));
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(() -> source);
        lifecycle.enable(REQUEST, bootstrap);

        source.availability.restarting();
        source.availability.restartFailed(StartupFailure.of("The built-in panel did not start again (boom).", "Restart the server."));
        assertEquals(CoreState.UNAVAILABLE, lifecycle.availability().state());

        failuresBeforeSuccess.set(0);
        source.availability.restarting();
        source.availability.restarted(endpoint());
        awaitCoreStart(bootstrap);

        awaitState(CoreState.RUNNING);
        assertTrue(loginVerdict().isAdmitted());
    }

    @Test
    void aPanelThatComesBackAfterAFailedRestartIsStillHeardWhenItRefusesThePlugin() throws Exception {
        FakeSource source = new FakeSource(CompletableFuture.completedFuture(endpoint()));
        RecordingBootstrap bootstrap = new RecordingBootstrap();
        lifecycle = remoteLifecycle(() -> source);
        lifecycle.enable(REQUEST, bootstrap);
        awaitCoreStart(bootstrap);
        source.availability.restarting();
        source.availability.restartFailed(StartupFailure.of("The built-in panel did not start again (boom).", "Restart the server."));
        source.availability.restarting();
        source.availability.restarted(endpoint());
        assertEquals(CoreState.RUNNING, lifecycle.availability().state());
        startupJson = INCOMPATIBLE_STARTUP_JSON;

        BackendConnections connections = bootstrap.sessions.get(0).getConnections();
        connections.report(connections.mismatchWith("9.0.0"));

        assertEquals(CoreState.INCOMPATIBLE, lifecycle.availability().state());
    }

    private LoginVerdict loginVerdict() {
        return lifecycle.entrance().admit(ATTEMPT).join();
    }

    private static LoginCheck admittingCheck() {
        LoginCheck check = mock(LoginCheck.class);
        when(check.check(any())).thenReturn(CompletableFuture.completedFuture(LoginVerdict.admitted()));
        return check;
    }

    private void awaitWarning(String expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (!logger.warnings().contains(expected) && System.nanoTime() < deadline) TimeUnit.MILLISECONDS.sleep(20);
        assertTrue(logger.warnings().contains(expected), logger.warnings().toString());
    }

    private void awaitWarningStartingWith(String prefix) throws InterruptedException {
        await(() -> logger.warnings().stream().anyMatch(line -> line.startsWith(prefix)));
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) TimeUnit.MILLISECONDS.sleep(5);
        assertTrue(condition.getAsBoolean(), "condition not met in time");
    }

    private void awaitSevere(String expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (!logger.severes().contains(expected) && System.nanoTime() < deadline) TimeUnit.MILLISECONDS.sleep(20);
        assertTrue(logger.severes().contains(expected), logger.severes().toString());
    }

    private PluginLifecycle remoteLifecycle(Supplier<BackendSource> source) throws IOException {
        writeRemoteConfig();
        PluginLifecycle remote = new PluginLifecycle(host, loader(), config -> source.get(), failures -> 0,
                TEST_MISMATCH_RETRY_MILLIS, selfUpdate);
        remote.load(() -> { });
        return remote;
    }

    @Test
    void anEmbeddedPanelOnTheGamePortIsRefusedBeforeItCanTakeThePort() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME), "mode: embedded", "embedded:", "  port: 25565");
        AtomicInteger sourcesCreated = new AtomicInteger();
        lifecycle = new PluginLifecycle(host, loader(), config -> {
            sourcesCreated.incrementAndGet();
            return reachableSource();
        }, failures -> 0);

        assertNull(lifecycle.load(() -> { }));
        lifecycle.enable(REQUEST, new RecordingBootstrap());

        assertEquals(0, sourcesCreated.get());
        assertTrue(logger.severes().stream().anyMatch(line ->
                        line.startsWith("modl is not running: connection.yml: embedded.port is 25565, the port players join on")),
                logger.severes().toString());
    }

    @Test
    void anEmbeddedPanelOnTheRconPortIsRefusedBeforeItCanTakeThePort() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME), "mode: embedded", "embedded:", "  port: 25575");
        host.rconPorts = Collections.singleton(25575);
        AtomicInteger sourcesCreated = new AtomicInteger();
        lifecycle = new PluginLifecycle(host, loader(), config -> {
            sourcesCreated.incrementAndGet();
            return reachableSource();
        }, failures -> 0);

        assertNull(lifecycle.load(() -> { }));
        lifecycle.enable(REQUEST, new RecordingBootstrap());

        assertEquals(0, sourcesCreated.get());
        assertTrue(logger.severes().stream().anyMatch(line ->
                        line.startsWith("modl is not running: connection.yml: embedded.port is 25575, the RCON port of this server")),
                logger.severes().toString());
    }

    private static Optional<String> instanceIdNamedBy(String startupBody) {
        return Optional.ofNullable(new Gson().fromJson(startupBody, StartupRequest.class).getServerInstanceId());
    }

    private void writeRemoteConfig() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME), "mode: remote", "remote:",
                "  url: \"http://127.0.0.1:1\"", "  api-key: \"modl_key\"");
    }

    private ConnectionConfigLoader loader() {
        return new ConnectionConfigLoader(dataFolder, PlatformType.SPIGOT, DetectedForwarding.none(), logger);
    }

    private BackendSource reachableSource() {
        return new FakeSource(CompletableFuture.completedFuture(endpoint()));
    }

    private BackendSource configuredKeySource() {
        return new FakeSource(CompletableFuture.completedFuture(endpoint()), () -> {}, () -> Optional.of(keyOnDisk));
    }

    private BackendEndpoint endpoint() {
        return BackendEndpoint.of("http://127.0.0.1:" + backend.getAddress().getPort(), "modl_key");
    }

    private final class FakeHost implements PluginHost {
        private volatile Optional<StartupFailure> unmetRequirement = Optional.empty();
        private volatile Set<Integer> gamePorts = Collections.singleton(25565);
        private volatile Set<Integer> rconPorts = Collections.emptySet();
        private final AtomicInteger mainThreadTasks = new AtomicInteger();
        private final Queue<Runnable> heldTasks = new ConcurrentLinkedQueue<>();
        private volatile boolean holdsMainThreadTasks;

        @Override public PlatformType platformType() { return PlatformType.SPIGOT; }
        @Override public Path dataFolder() { return dataFolder; }
        @Override public RecordingPluginLogger logger() { return logger; }
        @Override public void runOnMainThread(Runnable task) {
            mainThreadTasks.incrementAndGet();
            if (holdsMainThreadTasks) heldTasks.add(task);
            else task.run();
        }
        @Override public Optional<StartupFailure> unmetRequirement() { return unmetRequirement; }
        @Override public UpdateSite updateSite() { return TestUpdateSite.swappedAtStop(dataFolder.resolve("modl.jar")); }
        @Override public Set<Integer> gamePorts() { return gamePorts; }
        @Override public Set<Integer> rconPorts() { return rconPorts; }
    }

    private static final class FakeSource implements BackendSource {
        private final CompletableFuture<BackendEndpoint> endpoint;
        private final Runnable onShutdown;
        private final Supplier<Optional<String>> configuredApiKey;
        private volatile BackendAvailability availability = BackendAvailability.IGNORED;

        private FakeSource(CompletableFuture<BackendEndpoint> endpoint) {
            this(endpoint, () -> {});
        }

        private FakeSource(CompletableFuture<BackendEndpoint> endpoint, Runnable onShutdown) {
            this(endpoint, onShutdown, Optional::empty);
        }

        private FakeSource(CompletableFuture<BackendEndpoint> endpoint, Runnable onShutdown,
                           Supplier<Optional<String>> configuredApiKey) {
            this.endpoint = endpoint;
            this.onShutdown = onShutdown;
            this.configuredApiKey = configuredApiKey;
        }

        private static FakeSource failed(String message) {
            CompletableFuture<BackendEndpoint> failed = new CompletableFuture<>();
            failed.completeExceptionally(new EmbeddedServerException(message));
            return new FakeSource(failed);
        }

        @Override public void start(BackendAvailability given) { availability = given; }
        @Override public CompletableFuture<BackendEndpoint> endpoint() { return endpoint; }
        @Override public String currentPanelUrl() { return null; }
        @Override public String rejectedCredentialsRemedy() { return "Check remote.api-key."; }
        @Override public Optional<String> configuredApiKey() { return configuredApiKey.get(); }
        @Override public void shutdown() {
            endpoint.cancel(false);
            onShutdown.run();
        }
    }

    private void awaitCoreStart(RecordingBootstrap bootstrap) throws InterruptedException {
        assertTrue(bootstrap.started.await(WAIT_SECONDS, TimeUnit.SECONDS));
        PluginLifecycle starting = lifecycle;
        synchronized (starting) {
            assertFalse(bootstrap.sessions.isEmpty());
        }
    }

    private static final class RecordingBootstrap implements CoreBootstrap {
        private final List<CoreState> statesWhenPrepared = new CopyOnWriteArrayList<>();
        private final List<BackendSession> sessions = new CopyOnWriteArrayList<>();
        private final CountDownLatch started = new CountDownLatch(1);
        private final AtomicInteger preparations = new AtomicInteger();
        private final AtomicInteger stops = new AtomicInteger();
        private final Throwable prepareFailure;
        private final Throwable connectFailure;
        private final Runnable onStop;

        private RecordingBootstrap() {
            this(null, null, () -> { });
        }

        private RecordingBootstrap(Throwable prepareFailure, Throwable connectFailure, Runnable onStop) {
            this.prepareFailure = prepareFailure;
            this.connectFailure = connectFailure;
            this.onStop = onStop;
        }

        private static RecordingBootstrap failingToPrepare(Throwable failure) {
            return new RecordingBootstrap(failure, null, () -> { });
        }

        private static RecordingBootstrap failingToConnect(Throwable failure) {
            return new RecordingBootstrap(null, failure, () -> { });
        }

        private static RecordingBootstrap stoppingWith(Runnable onStop) {
            return new RecordingBootstrap(null, null, onStop);
        }

        @Override
        public void prepare(CoreAvailability availability) {
            preparations.incrementAndGet();
            statesWhenPrepared.add(availability.state());
            rethrow(prepareFailure);
        }

        @Override
        public synchronized LoginCheck connect(BackendSession session) {
            rethrow(connectFailure);
            sessions.add(session);
            started.countDown();
            return ADMITTING_CHECK;
        }

        @Override
        public void stop() {
            stops.incrementAndGet();
            onStop.run();
        }

        private static void rethrow(Throwable failure) {
            if (failure instanceof RuntimeException runtime) throw runtime;
            if (failure instanceof Error error) throw error;
        }
    }
}
