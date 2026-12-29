package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.connection.config.EmbeddedSettings;
import gg.modl.minecraft.core.embedded.EmbeddedBackendAssembly;
import gg.modl.minecraft.core.embedded.EmbeddedServerException;
import gg.modl.minecraft.core.embedded.EmbeddedServerHandle;
import gg.modl.minecraft.core.embedded.PanelLauncher;
import gg.modl.minecraft.core.embedded.PanelRestartReason;
import gg.modl.minecraft.core.selfupdate.HostedPanel;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Throwables;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

final class EmbeddedBackendSource implements BackendSource {
    static final String RESTART_THREAD = "modl-embedded-restart";

    private final PanelLauncher launcher;
    private final StartupWatch watch;
    private final PluginLogger logger;
    private final ExecutorService restarts;
    private BackendAvailability availability = BackendAvailability.IGNORED;
    private @Nullable CompletableFuture<EmbeddedServerHandle> server;
    private @Nullable CompletableFuture<EmbeddedServerHandle> watched;
    private @Nullable CompletableFuture<BackendEndpoint> endpoint;
    private boolean stopped;
    private boolean restartQueued;
    private int generation;
    private volatile @Nullable EmbeddedServerHandle handle;

    EmbeddedBackendSource(PanelLauncher launcher, StartupWatch watch, PluginLogger logger) {
        this.launcher = launcher;
        this.watch = watch;
        this.logger = logger;
        this.restarts = restartThread();
    }

    static EmbeddedBackendSource forPlugin(EmbeddedSettings settings, Path dataFolder, String configPath, PluginLogger logger) {
        EmbeddedBackendAssembly assembly = EmbeddedBackendAssembly.forPlugin(settings, dataFolder, configPath, logger);
        return new EmbeddedBackendSource(assembly, new StartupWatch(assembly.progress(), assembly::updating, logger,
                assembly.serverLog()), logger);
    }

    @Override
    public synchronized void start(BackendAvailability availability) {
        this.availability = availability;
        if (server == null && !stopped) server = launchGeneration(generation);
    }

    @Override
    public synchronized CompletableFuture<BackendEndpoint> endpoint() {
        CompletableFuture<BackendEndpoint> known = endpoint;
        if (known != null) return known;
        CompletableFuture<EmbeddedServerHandle> launch = server;
        if (launch == null) return notRunning();
        CompletableFuture<EmbeddedServerHandle> watching = watch.watch(launch, launcher::recordStall);
        watched = watching;
        CompletableFuture<BackendEndpoint> connecting = watching.whenComplete((started, failure) -> {
            if (failure != null) abandon(launch);
        }).thenApply(EmbeddedBackendSource::connected);
        endpoint = connecting;
        return connecting;
    }

    @Override
    public @Nullable String currentPanelUrl() {
        EmbeddedServerHandle current = handle;
        return current == null ? null : current.publicUrl();
    }

    @Override
    public HostedPanel hostedPanel() {
        return launcher.hostedPanel();
    }

    @Override
    public String rejectedCredentialsRemedy() {
        return "The built-in panel rejected this server's internal key. Restart the server.";
    }

    @Override
    public Optional<String> configuredApiKey() {
        return Optional.empty();
    }

    @Override
    public void shutdown() {
        synchronized (this) {
            stopped = true;
            handle = null;
            CompletableFuture<EmbeddedServerHandle> watching = watched;
            if (watching != null) watching.cancel(false);
            CompletableFuture<EmbeddedServerHandle> launch = server;
            if (launch != null) abandon(launch);
            server = null;
            watched = null;
            endpoint = null;
        }
        restarts.shutdown();
        launcher.shutdown();
    }

    private synchronized CompletableFuture<EmbeddedServerHandle> launchGeneration(int launched) {
        CompletableFuture<EmbeddedServerHandle> launch = launcher.launch(reason -> requestRestart(launched, reason));
        server = launch;
        Futures.whenSucceeded(launch, started -> adoptIfCurrent(launch, started), logger);
        return launch;
    }

    private synchronized void adoptIfCurrent(CompletableFuture<EmbeddedServerHandle> launch, EmbeddedServerHandle started) {
        if (!stopped && launch == server) handle = started;
    }

    private void requestRestart(int requestedBy, PanelRestartReason reason) {
        synchronized (this) {
            if (stopped || requestedBy != generation || restartQueued) return;
            restartQueued = true;
        }
        try {
            restarts.execute(() -> restart(reason));
        } catch (RejectedExecutionException stopping) {
            logger.debug("The built-in panel restart was not started because the plugin is stopping: " + stopping);
        }
    }

    private void restart(PanelRestartReason reason) {
        CompletableFuture<EmbeddedServerHandle> previous;
        BackendAvailability listener;
        synchronized (this) {
            restartQueued = false;
            if (stopped) return;
            generation++;
            previous = server;
            server = null;
            handle = null;
            listener = availability;
        }
        listener.restarting();
        logger.info(reason.starting());
        if (previous != null) abandon(previous);
        CompletableFuture<EmbeddedServerHandle> watching = launchReplacement();
        if (watching == null) return;
        try {
            watching.join();
            adopted(listener);
        } catch (CompletionException | CancellationException failed) {
            fail(reason, failed, listener);
        }
    }

    private synchronized @Nullable CompletableFuture<EmbeddedServerHandle> launchReplacement() {
        if (stopped) return null;
        CompletableFuture<EmbeddedServerHandle> replacement = launchGeneration(generation);
        CompletableFuture<EmbeddedServerHandle> watching = watch.watch(replacement, launcher::recordStall);
        watched = watching;
        Futures.whenComplete(watching, (started, failure) -> {
            if (failure != null) abandon(replacement);
        }, logger);
        return watching;
    }

    private void adopted(BackendAvailability listener) {
        synchronized (this) {
            if (stopped) return;
        }
        listener.restarted();
    }

    private void fail(PanelRestartReason reason, RuntimeException failed, BackendAvailability listener) {
        synchronized (this) {
            if (stopped) return;
        }
        Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
        listener.restartFailed(StartupFailure.of(reason.notStarted() + " (" + Throwables.describe(cause) + ").", reason.remedy()));
    }

    private static BackendEndpoint connected(EmbeddedServerHandle started) {
        return started.endpoint();
    }

    private static CompletableFuture<BackendEndpoint> notRunning() {
        CompletableFuture<BackendEndpoint> failed = new CompletableFuture<>();
        failed.completeExceptionally(new EmbeddedServerException("The built-in panel is not running."));
        return failed;
    }

    private void abandon(CompletableFuture<EmbeddedServerHandle> launch) {
        if (!launch.cancel(false)) Futures.whenSucceeded(launch, EmbeddedServerHandle::close, logger);
    }

    private static ExecutorService restartThread() {
        ClassLoader pluginLoader = EmbeddedBackendSource.class.getClassLoader();
        return new ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), runnable -> {
            Thread thread = new Thread(runnable, RESTART_THREAD);
            thread.setDaemon(true);
            thread.setContextClassLoader(pluginLoader);
            return thread;
        });
    }
}
