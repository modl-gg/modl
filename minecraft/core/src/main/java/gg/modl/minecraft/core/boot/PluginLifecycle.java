package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.api.http.request.StartupRequest;
import gg.modl.minecraft.core.connection.BackendClientIdentity;
import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.connection.ConnectionConfig;
import gg.modl.minecraft.core.connection.ConnectionConfigException;
import gg.modl.minecraft.core.connection.ConnectionConfigLoader;
import gg.modl.minecraft.core.connection.GamePortGuard;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Function;
import java.util.function.IntToLongFunction;

public final class PluginLifecycle {
    private final PluginHost host;
    private final PluginLogger logger;
    private final ConnectionConfigLoader configLoader;
    private final Function<ConnectionConfig, BackendSource> sources;
    private final IntToLongFunction retryDelaysMillis;
    private final long mismatchRetryMillis;
    private final BackendClientIdentity identity;
    private final VersionMismatchReports mismatches = new VersionMismatchReports();
    private final LoginEntrance entrance = new LoginEntrance();
    private final CoreAvailability availability = () -> this.state;
    private final BackendAvailability backendAvailability = new BackendAvailability() {
        @Override
        public void restarting() {
            onBackendRestarting();
        }

        @Override
        public void restarted() {
            onBackendRestarted();
        }

        @Override
        public void restartFailed(StartupFailure failure) {
            failClosed(failure);
        }
    };
    private volatile CoreState state = CoreState.STARTING;
    private @Nullable BootLocale locale;
    private boolean loaded;
    private boolean prerequisitesMet;
    private @Nullable ConnectionConfig config;
    private @Nullable StartupFailure loadFailure;
    private @Nullable BackendSource source;
    private @Nullable CoreBootstrap bootstrap;
    private @Nullable BackendConnector connector;
    private @Nullable StartupRequest startupRequest;
    private boolean corePrepared;
    private @Nullable StartupFailureAnnouncer failureAnnouncer;
    private boolean stopped;
    private @Nullable VersionMismatchFailure shownMismatch;
    private @Nullable VersionMismatchFailure refusedAttempt;
    private @Nullable BackendConnections runningConnections;
    private @Nullable CompatibilityProbe probe;
    private Runnable stopListeningForRefusals = PluginLifecycle::nothingToStop;

    public PluginLifecycle(PluginHost host, ProxyForwarding forwarding) {
        this(host, new ConnectionConfigLoader(host.dataFolder(), host.platformType(), forwarding, host.logger()));
    }

    private PluginLifecycle(PluginHost host, ConnectionConfigLoader configLoader) {
        this(host, configLoader,
                loaded -> BackendSource.forConfig(loaded, host.dataFolder(), configLoader.displayPath(), host.logger(),
                        configLoader::readRemoteApiKey),
                BackendConnector.DEFAULT_RETRY_DELAYS_MILLIS);
    }

    PluginLifecycle(PluginHost host, ConnectionConfigLoader configLoader, Function<ConnectionConfig, BackendSource> sources,
                    IntToLongFunction retryDelaysMillis) {
        this(host, configLoader, sources, retryDelaysMillis, BackendConnector.MISMATCH_RETRY_MILLIS);
    }

    PluginLifecycle(PluginHost host, ConnectionConfigLoader configLoader, Function<ConnectionConfig, BackendSource> sources,
                    IntToLongFunction retryDelaysMillis, long mismatchRetryMillis) {
        this.host = host;
        this.logger = host.logger();
        this.configLoader = configLoader;
        this.sources = sources;
        this.retryDelaysMillis = retryDelaysMillis;
        this.mismatchRetryMillis = mismatchRetryMillis;
        this.identity = BackendClientIdentity.newBoot(host.platformType());
    }

    public synchronized @Nullable ConnectionConfig load(Runnable prerequisites) {
        if (loaded) return config;
        loaded = true;
        try {
            prerequisites.run();
            prerequisitesMet = true;
            Optional<StartupFailure> unmetRequirement = host.unmetRequirement();
            if (unmetRequirement.isPresent()) {
                recordLoadFailure(unmetRequirement.get());
                return config;
            }
            ConnectionConfig loadedConfig = configLoader.load();
            GamePortGuard.requireOwnPanelPort(loadedConfig, host.gamePorts(), host.rconPorts());
            if (loadedConfig.getMode().runsCore()) {
                BackendSource started = sources.apply(loadedConfig);
                source = started;
                started.start(backendAvailability);
            }
            config = loadedConfig;
        } catch (ConnectionConfigException invalid) {
            recordLoadFailure(invalid.getMessage(), "Edit " + configPath() + " and restart the " + serverNoun() + ".");
        } catch (RuntimeException | LinkageError failure) {
            logger.warning("modl failed to load", failure);
            recordLoadFailure("modl failed to load (" + describe(failure) + ").", checkErrorsRemedy());
        }
        return config;
    }

    public synchronized @Nullable ConnectionConfig config() {
        return config;
    }

    public synchronized boolean prerequisitesMet() {
        return prerequisitesMet;
    }

    public synchronized void failClosedOnLoadFailure() {
        if (!loaded) throw new IllegalStateException("modl has not been loaded yet");
        StartupFailure failure = loadFailure;
        if (failure == null) throw new IllegalStateException("modl loaded; enable its core instead");
        failClosed(failure);
    }

    public String configPath() {
        return configLoader.displayPath();
    }

    public ConnectionConfig reloadConnectionConfig() {
        return configLoader.load();
    }

    public synchronized void enable(StartupRequest request, CoreBootstrap coreBootstrap) {
        if (stopped || bootstrap != null) return;
        bootstrap = coreBootstrap;
        startupRequest = request;
        denyLogins(CoreState.STARTING.refusalMessageKey(), Collections.<String, String>emptyMap());
        try {
            prepareAndConnect(request, coreBootstrap);
        } catch (RuntimeException | LinkageError failure) {
            failToStart(failure);
        }
    }

    public CoreAvailability availability() {
        return availability;
    }

    public LoginEntrance entrance() {
        return entrance;
    }

    public void failClosed(String reason, String remedy) {
        failClosed(StartupFailure.of(reason, remedy));
    }

    public synchronized void failClosed(StartupFailure failure) {
        if (stopped) return;
        state = CoreState.UNAVAILABLE;
        cancelConnector();
        stopListeningForRefusals.run();
        stopProbe();
        denyLogins(failure.getLoginMessageKey(), failure.getLoginMessagePlaceholders());
        stopFailureAnnouncer();
        failureAnnouncer = StartupFailureAnnouncer.start(logger, failure.getReason(), failure.getRemedy());
    }

    public void shutdown() {
        boolean stopPreparedCore;
        BackendSource running;
        synchronized (this) {
            stopped = true;
            state = CoreState.UNAVAILABLE;
            cancelConnector();
            stopFailureAnnouncer();
            stopListeningForRefusals.run();
            stopProbe();
            stopPreparedCore = corePrepared;
            corePrepared = false;
            running = source;
            source = null;
        }
        if (stopPreparedCore) stopCore();
        synchronized (this) {
            denyLogins(CoreState.UNAVAILABLE.refusalMessageKey(), Collections.<String, String>emptyMap());
        }
        if (running != null) running.shutdown();
    }

    private void prepareAndConnect(StartupRequest request, CoreBootstrap coreBootstrap) {
        if (!loaded) load(PluginLifecycle::nothingToStop);
        StartupFailure loadFailed = loadFailure;
        if (loadFailed != null) {
            failClosed(loadFailed);
            if (prerequisitesMet) prepareRefusingCore(coreBootstrap);
            return;
        }
        BackendSource connecting = source;
        if (connecting == null) throw new IllegalStateException(modeName() + " does not run the modl core");
        prepareCore(coreBootstrap);
        CompletableFuture<BackendEndpoint> endpoint = connecting.endpoint();
        Futures.whenComplete(endpoint, (ready, failure) -> connectOnceAvailable(request, connecting, endpoint), logger);
    }

    private void prepareCore(CoreBootstrap coreBootstrap) {
        try {
            coreBootstrap.prepare(availability);
        } catch (RuntimeException | LinkageError failure) {
            stopCore();
            throw failure;
        }
        corePrepared = true;
    }

    private void prepareRefusingCore(CoreBootstrap coreBootstrap) {
        try {
            prepareCore(coreBootstrap);
        } catch (RuntimeException | LinkageError failure) {
            logger.warning("modl could not register its commands", failure);
        }
    }

    private synchronized void connectOnceAvailable(StartupRequest request, BackendSource connecting,
                                                   CompletableFuture<BackendEndpoint> endpoint) {
        if (stopped || connecting != source) return;
        try {
            Optional<BackendEndpoint> available = availableEndpoint(endpoint);
            if (!available.isPresent()) return;
            BackendConnections connections = new BackendConnections(available.get(), identity, mismatches);
            BackendConnector started = startupConnector(configuredKeyCall(connecting, connections, request), connections,
                    connecting);
            connector = started;
            started.connect();
        } catch (RuntimeException | LinkageError failure) {
            failToStart(failure);
        }
    }

    private Optional<BackendEndpoint> availableEndpoint(CompletableFuture<BackendEndpoint> endpoint) {
        try {
            return Optional.of(endpoint.join());
        } catch (CompletionException | CancellationException unavailable) {
            Throwable wrapped = unavailable.getCause();
            Throwable cause = wrapped != null ? wrapped : unavailable;
            failClosed(describe(cause), "Fix the problem and restart the " + serverNoun()
                    + ", or connect to a separately hosted modl server with mode: remote in " + configPath() + ".");
            return Optional.empty();
        }
    }

    private static StartupCall configuredKeyCall(BackendSource connecting, BackendConnections connections,
                                                 StartupRequest request) {
        return new ConfiguredKeyStartupCall(connecting, connections, new StartupClient(connections, request));
    }

    private BackendConnector startupConnector(StartupCall client, BackendConnections connections,
                                              BackendSource connecting) {
        return new BackendConnector(client, connecting.rejectedCredentialsRemedy(), logger,
                startup -> onConnected(BackendSession.create(connections, startup, connecting)), retryDelaysMillis,
                this::onStartupAttemptFailed, this::recordStartupRefusal, mismatchRetryMillis);
    }

    private void onConnected(BackendSession session) {
        synchronized (this) {
            if (stopped) return;
        }
        try {
            host.runOnMainThread(() -> startCore(session));
        } catch (RuntimeException schedulerStopped) {
            logger.debug("The modl start was not scheduled because the plugin is stopping: " + schedulerStopped);
        }
    }

    private synchronized void startCore(BackendSession session) {
        CoreBootstrap core = bootstrap;
        if (stopped || !awaitingFirstStart() || core == null) return;
        try {
            entrance.attach(core.connect(session));
        } catch (RuntimeException | LinkageError failure) {
            failToStart(failure);
            return;
        }
        state = CoreState.RUNNING;
        connector = null;
        stopFailureAnnouncer();
        allowLogins();
        shownMismatch = null;
        BackendConnections connections = session.getConnections();
        runningConnections = connections;
        stopListeningForRefusals.run();
        Runnable stopListeningForMismatches = mismatches.listen(this::onRefusedWhileRunning);
        Runnable stopListeningForRejectedKeys = connections.onKeyRejected(this::onKeyRejectedWhileRunning);
        stopListeningForRefusals = () -> {
            stopListeningForMismatches.run();
            stopListeningForRejectedKeys.run();
        };
    }

    private boolean awaitingFirstStart() {
        return runningConnections == null && (state == CoreState.STARTING || state == CoreState.INCOMPATIBLE);
    }

    private synchronized void recordStartupRefusal(VersionMismatchFailure mismatch) {
        refusedAttempt = mismatch;
    }

    private synchronized void onStartupAttemptFailed() {
        VersionMismatchFailure refusal = refusedAttempt;
        refusedAttempt = null;
        if (stopped || !awaitingFirstStart()) return;
        if (refusal != null) {
            showStartupMismatch(refusal);
        } else {
            showStartupUnreachable();
        }
    }

    private void showStartupMismatch(VersionMismatchFailure mismatch) {
        if (mismatch.sameAs(shownMismatch)) return;
        state = CoreState.INCOMPATIBLE;
        shownMismatch = mismatch;
        denyLogins(state.refusalMessageKey(), Collections.<String, String>emptyMap());
        announce(mismatch);
    }

    private void showStartupUnreachable() {
        if (state != CoreState.INCOMPATIBLE) return;
        state = CoreState.STARTING;
        shownMismatch = null;
        stopFailureAnnouncer();
        denyLogins(state.refusalMessageKey(), Collections.<String, String>emptyMap());
    }

    private synchronized void onRefusedWhileRunning(VersionMismatchFailure mismatch) {
        BackendConnections connections = runningConnections;
        if (stopped || !isConnectedCore() || connections == null) return;
        cancelConnector();
        state = CoreState.INCOMPATIBLE;
        announce(mismatch);
        probe = CompatibilityProbe.start(connections, logger, () -> onMainThread(this::resumeCompatible));
        denyLogins(CoreState.INCOMPATIBLE.refusalMessageKey(), Collections.<String, String>emptyMap());
    }

    private synchronized void onBackendRestarting() {
        if (stopped || runningConnections == null) return;
        cancelConnector();
        stopProbe();
        state = CoreState.STARTING;
        denyLogins(CoreState.STARTING.refusalMessageKey(), Collections.<String, String>emptyMap());
    }

    private synchronized void onBackendRestarted() {
        BackendConnections connections = runningConnections;
        if (stopped || connections == null || state != CoreState.STARTING) return;
        state = CoreState.RUNNING;
        stopFailureAnnouncer();
        allowLogins();
        logger.info("The built-in panel restarted. Players can join again.");
        connections.reportKeyAccepted();
    }

    private synchronized void onKeyRejectedWhileRunning() {
        BackendConnections connections = runningConnections;
        BackendSource connecting = source;
        StartupRequest request = startupRequest;
        if (stopped || state != CoreState.RUNNING || connections == null || connecting == null || request == null) return;
        state = CoreState.KEY_REJECTED;
        denyLogins(CoreState.KEY_REJECTED.refusalMessageKey(), Collections.<String, String>emptyMap());
        BackendConnector renewal = new BackendConnector(configuredKeyCall(connecting, connections, request),
                connecting.rejectedCredentialsRemedy(), logger, startup -> onMainThread(this::resumeWithAcceptedKey),
                retryDelaysMillis, PluginLifecycle::nothingToStop, this::onRefusedWhileRunning, mismatchRetryMillis);
        connector = renewal;
        renewal.connect();
    }

    private boolean isConnectedCore() {
        return state == CoreState.RUNNING || state == CoreState.KEY_REJECTED;
    }

    private synchronized void resumeWithAcceptedKey() {
        BackendConnections connections = runningConnections;
        if (stopped || state != CoreState.KEY_REJECTED || connections == null) return;
        state = CoreState.RUNNING;
        connector = null;
        allowLogins();
        connections.reportKeyAccepted();
    }

    private synchronized void resumeCompatible() {
        BackendConnections connections = runningConnections;
        if (stopped || state != CoreState.INCOMPATIBLE || connections == null) return;
        state = CoreState.RUNNING;
        stopProbe();
        stopFailureAnnouncer();
        allowLogins();
        logger.info("The modl server accepts this plugin again.");
        connections.reportKeyAccepted();
    }

    private void onMainThread(Runnable task) {
        try {
            host.runOnMainThread(task);
        } catch (RuntimeException schedulerStopped) {
            logger.debug("A compatibility change was not scheduled because the plugin is stopping: " + schedulerStopped);
        }
    }

    private void announce(VersionMismatchFailure mismatch) {
        stopFailureAnnouncer();
        failureAnnouncer = StartupFailureAnnouncer.start(logger, mismatch.reason(), mismatch.remedy());
    }

    private void stopProbe() {
        CompatibilityProbe running = probe;
        if (running != null) running.stop();
        probe = null;
    }

    private void failToStart(Throwable failure) {
        logger.warning("modl failed to start", failure);
        failClosed("modl failed to start (" + describe(failure) + ").", checkErrorsRemedy());
    }

    private void stopCore() {
        entrance.detach();
        CoreBootstrap core = bootstrap;
        if (core == null) return;
        try {
            core.stop();
        } catch (RuntimeException | LinkageError failure) {
            logger.warning("modl did not stop cleanly", failure);
        }
    }

    private void recordLoadFailure(String reason, String remedy) {
        recordLoadFailure(StartupFailure.of(reason, remedy));
    }

    private void recordLoadFailure(StartupFailure failure) {
        config = null;
        loadFailure = failure;
    }

    private void cancelConnector() {
        BackendConnector running = connector;
        if (running != null) running.cancel();
        connector = null;
    }

    private void stopFailureAnnouncer() {
        StartupFailureAnnouncer announcer = failureAnnouncer;
        if (announcer != null) announcer.stop();
        failureAnnouncer = null;
    }

    private void denyLogins(String messageKey, Map<String, String> placeholders) {
        try {
            entrance.close(locale().message(messageKey, placeholders));
        } catch (RuntimeException | LinkageError unavailable) {
            entrance.close(LoginEntrance.LOCALE_UNAVAILABLE_REFUSAL);
            logger.warning("The login message " + messageKey + " could not be loaded: " + describe(unavailable));
        }
    }

    private void allowLogins() {
        entrance.open();
    }

    private BootLocale locale() {
        BootLocale loadedLocale = locale;
        if (loadedLocale == null) {
            loadedLocale = BootLocale.load(host.dataFolder(), logger);
            locale = loadedLocale;
        }
        return loadedLocale;
    }

    private String checkErrorsRemedy() {
        return "Check the errors above and restart the " + serverNoun() + ".";
    }

    private String serverNoun() {
        return host.platformType().isProxy() ? "proxy" : "server";
    }

    private String modeName() {
        ConnectionConfig loadedConfig = config;
        return loadedConfig == null ? "this connection mode" : "mode " + loadedConfig.getMode().yamlName();
    }

    private static String describe(Throwable failure) {
        String message = failure.getMessage();
        return message != null ? message : failure.getClass().getSimpleName();
    }

    private static void nothingToStop() {
    }
}
