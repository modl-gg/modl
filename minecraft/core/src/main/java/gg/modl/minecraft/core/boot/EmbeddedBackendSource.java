package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.connection.config.EmbeddedSettings;
import gg.modl.minecraft.core.embedded.ClosedPanelUnloader;
import gg.modl.minecraft.core.embedded.EmbeddedBackendAssembly;
import gg.modl.minecraft.core.embedded.EmbeddedServerException;
import gg.modl.minecraft.core.embedded.EmbeddedServerHandle;
import gg.modl.minecraft.core.embedded.HostThread;
import gg.modl.minecraft.core.embedded.PanelLauncher;
import gg.modl.minecraft.core.embedded.PanelRestartReason;
import gg.modl.minecraft.core.selfupdate.HostedPanel;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Throwables;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

final class EmbeddedBackendSource implements BackendSource, PanelWatchdog.Panel {
    static final String RESTART_THREAD = "modl-embedded-restart";

    private final PanelLauncher launcher;
    private final StartupWatch watch;
    private final PluginLogger logger;
    private final ExecutorService restarts;
    private final Predicate<BackendEndpoint> health;
    private final Consumer<WeakReference<ClassLoader>> unloader;
    private final PanelWatchdog watchdog;
    private @Nullable ScheduledExecutorService watchTimer;
    private BackendAvailability availability = BackendAvailability.IGNORED;
    private @Nullable CompletableFuture<EmbeddedServerHandle> server;
    private @Nullable CompletableFuture<EmbeddedServerHandle> watched;
    private @Nullable CompletableFuture<BackendEndpoint> endpoint;
    private boolean stopped;
    private boolean restartQueued;
    private boolean unresponsiveRestartFailed;
    private int generation;
    private volatile @Nullable EmbeddedServerHandle handle;

    EmbeddedBackendSource(PanelLauncher launcher, StartupWatch watch, PluginLogger logger) {
        this(launcher, watch, new PanelHealthProbe(), System::nanoTime, new ClosedPanelUnloader(logger), logger);
    }

    EmbeddedBackendSource(PanelLauncher launcher, StartupWatch watch, Predicate<BackendEndpoint> health, LongSupplier nanoClock,
                          Consumer<WeakReference<ClassLoader>> unloader, PluginLogger logger) {
        this.launcher = launcher;
        this.watch = watch;
        this.logger = logger;
        this.restarts = HostThread.start(RESTART_THREAD);
        this.health = health;
        this.unloader = unloader;
        this.watchdog = new PanelWatchdog(this, nanoClock, logger);
    }

    static EmbeddedBackendSource forPlugin(EmbeddedSettings settings, Path dataFolder, String configPath, PluginLogger logger) {
        EmbeddedBackendAssembly assembly = EmbeddedBackendAssembly.forPlugin(settings, dataFolder, configPath, logger);
        return new EmbeddedBackendSource(assembly, new StartupWatch(assembly.progress(), assembly::launchTouchesUpdate, logger,
                assembly.serverLog()), logger);
    }

    @Override
    public synchronized void start(BackendAvailability availability) {
        this.availability = availability;
        if (server != null || stopped) return;
        server = launchGeneration(generation);
        watchTimer = watchdog.start();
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
            if (watchTimer != null) watchTimer.shutdownNow();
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
        ClosedPanel closed = closeRunningPanel(reason);
        if (closed == null) return;
        if (closed.loader != null) unloader.accept(closed.loader);
        CompletableFuture<EmbeddedServerHandle> watching = launchReplacement();
        if (watching == null) return;
        try {
            adopted(closed.listener, watching.join().endpoint());
        } catch (CompletionException | CancellationException failed) {
            fail(reason, failed, closed.listener);
        }
    }

    private @Nullable ClosedPanel closeRunningPanel(PanelRestartReason reason) {
        CompletableFuture<EmbeddedServerHandle> running;
        ClosedPanel closed;
        synchronized (this) {
            restartQueued = false;
            if (stopped) return null;
            unresponsiveRestartFailed = false;
            generation++;
            running = server;
            server = null;
            watched = null;
            closed = new ClosedPanel(availability, handle);
            handle = null;
        }
        closed.listener.restarting();
        logger.info(reason.starting());
        if (running != null) abandon(running);
        return closed;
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

    private void adopted(BackendAvailability listener, BackendEndpoint adopted) {
        synchronized (this) {
            if (stopped) return;
            endpoint = CompletableFuture.completedFuture(adopted);
        }
        listener.restarted(adopted);
    }

    private void fail(PanelRestartReason reason, RuntimeException failed, BackendAvailability listener) {
        synchronized (this) {
            if (stopped) return;
            unresponsiveRestartFailed = reason == PanelRestartReason.UNRESPONSIVE;
        }
        Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
        listener.restartFailed(StartupFailure.of(reason.notStarted() + " (" + Throwables.describe(cause) + ").", reason.remedy()));
    }

    @Override
    public boolean shouldAnswer() {
        EmbeddedServerHandle running;
        synchronized (this) {
            if (stopped || restartQueued || launcher.updating()) return false;
            running = handle;
            if (running == null) return unresponsiveRestartFailed;
        }
        return !running.movingDatabase();
    }

    @Override
    public boolean answers() {
        EmbeddedServerHandle running = handle;
        return running != null && health.test(running.endpoint());
    }

    @Override
    public void restart() {
        int current;
        synchronized (this) {
            current = generation;
        }
        requestRestart(current, PanelRestartReason.UNRESPONSIVE);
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

    private static final class ClosedPanel {
        private final BackendAvailability listener;
        private final @Nullable WeakReference<ClassLoader> loader;

        private ClosedPanel(BackendAvailability listener, @Nullable EmbeddedServerHandle handle) {
            this.listener = listener;
            this.loader = handle == null ? null : handle.loader();
        }
    }
}
