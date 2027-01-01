package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.api.http.request.StartupRequest;
import gg.modl.minecraft.core.connection.BackendClientIdentity;
import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.connection.DetectedForwarding;
import gg.modl.minecraft.core.connection.GamePortGuard;
import gg.modl.minecraft.core.connection.config.ConnectionConfig;
import gg.modl.minecraft.core.connection.config.ConnectionConfigException;
import gg.modl.minecraft.core.connection.config.ConnectionConfigLoader;
import gg.modl.minecraft.core.embedded.EmbeddedServerException;
import gg.modl.minecraft.core.selfupdate.HostedPanel;
import gg.modl.minecraft.core.selfupdate.SelfUpdate;
import gg.modl.minecraft.core.selfupdate.SelfUpdateAgent;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Throwables;
import gg.modl.update.plugin.PluginServerRole;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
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
    private final SelfUpdate selfUpdate;
    private final VersionMismatchReports mismatches = new VersionMismatchReports();
    private final LoginEntrance entrance = new LoginEntrance();
    private final CoreAvailability availability = new CoreAvailability() {
        @Override
        public CoreState state() {
            return state;
        }

        @Override
        public String updateStatus() {
            return selfUpdate.describe();
        }
    };
    private final BackendAvailability backendAvailability = new BackendAvailability() {
        @Override
        public void restarting() {
            onBackendRestarting();
        }

        @Override
        public void restarted(BackendEndpoint endpoint) {
            onBackendRestarted(endpoint);
        }

        @Override
        public void restartFailed(StartupFailure failure) {
            onBackendRestartFailed(failure);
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
    private @Nullable BackendConnections connections;
    private @Nullable BackendEndpoint restartedAt;
    private @Nullable BackendConnector connector;
    private @Nullable StartupRequest startupRequest;
    private boolean corePrepared;
    private boolean startsWithTheNextPanel;
    private @Nullable StartupFailureAnnouncer failureAnnouncer;
    private boolean stopped;
    private @Nullable VersionMismatchFailure shownMismatch;
    private @Nullable String shownRemedy;
    private @Nullable BackendSession runningSession;
    private Runnable stopListeningForRefusals = PluginLifecycle::nothingToStop;

    public PluginLifecycle(PluginHost host, DetectedForwarding forwarding) {
        this(host, new ConnectionConfigLoader(host.dataFolder(), host.platformType(), forwarding, host.logger()));
    }

    private PluginLifecycle(PluginHost host, ConnectionConfigLoader configLoader) {
        this(host, configLoader,
                loaded -> BackendSource.forConfig(loaded, host.dataFolder(), configLoader.displayPath(), host.logger(),
                        () -> configuredRemoteApiKey(configLoader)),
                BackendConnector.DEFAULT_RETRY_DELAYS_MILLIS, BackendConnector.MISMATCH_RETRY_MILLIS,
                SelfUpdateAgent.forPlugin(host));
    }

    PluginLifecycle(PluginHost host, ConnectionConfigLoader configLoader, Function<ConnectionConfig, BackendSource> sources,
                    IntToLongFunction retryDelaysMillis) {
        this(host, configLoader, sources, retryDelaysMillis, BackendConnector.MISMATCH_RETRY_MILLIS, SelfUpdate.NONE);
    }

    PluginLifecycle(PluginHost host, ConnectionConfigLoader configLoader, Function<ConnectionConfig, BackendSource> sources,
                    IntToLongFunction retryDelaysMillis, long mismatchRetryMillis, SelfUpdate selfUpdate) {
        this.host = host;
        this.logger = host.logger();
        this.configLoader = configLoader;
        this.sources = sources;
        this.retryDelaysMillis = retryDelaysMillis;
        this.mismatchRetryMillis = mismatchRetryMillis;
        this.identity = BackendClientIdentity.newBoot(host.platformType(), PluginServerRole.CORE);
        this.selfUpdate = selfUpdate;
        selfUpdate.onReportChanged(this::onUpdateReportChanged);
    }

    public synchronized @Nullable ConnectionConfig load(Runnable prerequisites) {
        if (loaded) return config;
        loaded = true;
        Optional<StartupFailure> returning = beginSelfUpdate();
        if (returning.isPresent()) {
            recordLoadFailure(returning.get());
            return config;
        }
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
            BackendSource running = source;
            selfUpdate.configure(loadedConfig, running == null ? HostedPanel.NONE : running.hostedPanel());
        } catch (UnmetPrerequisiteException unmet) {
            recordLoadFailure(unmet.failure());
        } catch (ConnectionConfigException invalid) {
            recordLoadFailure(StartupFailure.of(String.valueOf(invalid.getMessage()),
                    "Edit " + configPath() + " and restart the " + serverNoun() + ".").blamingTheHost());
        } catch (RuntimeException | LinkageError failure) {
            logger.warning("modl failed to load", failure);
            StartupFailure failed = StartupFailure.of("modl failed to load (" + Throwables.describe(failure) + ").", checkErrorsRemedy());
            recordLoadFailure(prerequisitesMet || !(failure.getCause() instanceof IOException) ? failed : failed.blamingTheHost());
        }
        return config;
    }

    private Optional<StartupFailure> beginSelfUpdate() {
        try {
            return selfUpdate.begin();
        } catch (RuntimeException | LinkageError failure) {
            logger.warning("modl could not check its last update", failure);
            return Optional.empty();
        }
    }

    public SelfUpdate selfUpdate() {
        return selfUpdate;
    }

    public synchronized @Nullable ConnectionConfig config() {
        return config;
    }

    public String configPath() {
        return configLoader.displayPath();
    }

    public Optional<String> configuredRemoteApiKey() {
        return configuredRemoteApiKey(configLoader);
    }

    private static Optional<String> configuredRemoteApiKey(ConnectionConfigLoader configLoader) {
        return configLoader.readRemoteApiKey().filter(key -> !key.trim().isEmpty());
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
        denyLogins(failure.getLoginMessageKey(), failure.getLoginMessagePlaceholders());
        stopFailureAnnouncer();
        failureAnnouncer = StartupFailureAnnouncer.start(logger, failure.getReason(), failure.getRemedy());
        selfUpdate.startFailed(failure);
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
        selfUpdate.shutdown();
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
            BackendEndpoint moved = restartedAt;
            connect(request, connecting, moved != null ? moved : available.get());
        } catch (RuntimeException | LinkageError failure) {
            failToStart(failure);
        }
    }

    private void connect(StartupRequest request, BackendSource connecting, BackendEndpoint endpoint) {
        BackendConnections opened = new BackendConnections(endpoint, identity, mismatches, selfUpdate);
        connections = opened;
        BackendConnector started = startupConnector(configuredKeyCall(connecting, opened, request), opened, connecting);
        connector = started;
        started.connect();
    }

    private Optional<BackendEndpoint> availableEndpoint(CompletableFuture<BackendEndpoint> endpoint) {
        try {
            return Optional.of(endpoint.join());
        } catch (CompletionException | CancellationException unavailable) {
            Throwable wrapped = unavailable.getCause();
            Throwable cause = wrapped != null ? wrapped : unavailable;
            StartupFailure failed = StartupFailure.of(Throwables.describe(cause), "Fix the problem and restart the " + serverNoun()
                    + ", or connect to a separately hosted modl server with mode: remote in " + configPath() + ".");
            failClosed(causedByTheHost(cause) ? failed.blamingTheHost() : failed);
            return Optional.empty();
        }
    }

    private static boolean causedByTheHost(Throwable cause) {
        return cause instanceof EmbeddedServerException && ((EmbeddedServerException) cause).causedByTheHost();
    }

    private static StartupCall configuredKeyCall(BackendSource connecting, BackendConnections connections,
                                                 StartupRequest request) {
        return new ConfiguredKeyStartupCall(connecting, connections, new StartupClient(connections, request));
    }

    private BackendConnector startupConnector(StartupCall client, BackendConnections connections,
                                              BackendSource connecting) {
        return new BackendConnector(client, connecting.rejectedCredentialsRemedy(), logger,
                startup -> onConnected(BackendSession.create(connections, startup, connecting)), retryDelaysMillis,
                this::onStartupAttemptFailed, mismatchRetryMillis);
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
        runningSession = session;
        listenForRefusals(session);
        selfUpdate.connected();
    }

    private void listenForRefusals(BackendSession session) {
        stopListeningForRefusals.run();
        Runnable stopListeningForMismatches = mismatches.listen(this::onRefused);
        Runnable stopListeningForRejectedKeys = session.getConnections().onKeyRejected(this::onKeyRejectedWhileRunning);
        stopListeningForRefusals = () -> {
            stopListeningForMismatches.run();
            stopListeningForRejectedKeys.run();
        };
    }

    private boolean awaitingFirstStart() {
        return runningSession == null && (state == CoreState.STARTING || state == CoreState.INCOMPATIBLE);
    }

    private synchronized void onStartupAttemptFailed(Throwable failure) {
        if (stopped || !awaitingFirstStart()) return;
        if (failure instanceof VersionMismatchFailure) {
            VersionMismatchFailure mismatch = (VersionMismatchFailure) failure;
            selfUpdate.refused(mismatch.compatibility());
            showStartupMismatch(mismatch);
        } else {
            selfUpdate.unreachable();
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

    private synchronized void onRefused(VersionMismatchFailure mismatch) {
        if (stopped || runningSession == null || !(state == CoreState.RUNNING || isReconnecting())) return;
        selfUpdate.refused(mismatch.compatibility());
        state = CoreState.INCOMPATIBLE;
        denyLogins(state.refusalMessageKey(), Collections.<String, String>emptyMap());
        if (!mismatch.sameAs(shownMismatch)) {
            shownMismatch = mismatch;
            announce(mismatch);
        }
        reconnect();
    }

    private synchronized void onBackendRestarting() {
        if (stopped || runningSession == null) return;
        cancelConnector();
        shownMismatch = null;
        state = CoreState.STARTING;
        denyLogins(CoreState.STARTING.refusalMessageKey(), Collections.<String, String>emptyMap());
    }

    private synchronized void onBackendRestarted(BackendEndpoint endpoint) {
        restartedAt = endpoint;
        BackendConnections opened = connections;
        if (opened != null) opened.restartedAt(endpoint);
        BackendSession session = runningSession;
        if (session == null) startWith(endpoint);
        if (stopped || session == null || state != CoreState.STARTING) return;
        state = CoreState.RUNNING;
        listenForRefusals(session);
        stopFailureAnnouncer();
        allowLogins();
        logger.info("The built-in panel restarted. Players can join again.");
        session.getConnections().reportKeyAccepted();
    }

    private void startWith(BackendEndpoint endpoint) {
        StartupRequest request = startupRequest;
        BackendSource connecting = source;
        if (stopped || !startsWithTheNextPanel || request == null || connecting == null) return;
        startsWithTheNextPanel = false;
        state = CoreState.STARTING;
        shownMismatch = null;
        stopFailureAnnouncer();
        denyLogins(state.refusalMessageKey(), Collections.<String, String>emptyMap());
        connect(request, connecting, endpoint);
    }

    private synchronized void onBackendRestartFailed(StartupFailure failure) {
        if (awaitingFirstStart()) startsWithTheNextPanel = true;
        failClosed(failure);
    }

    private synchronized void onKeyRejectedWhileRunning() {
        if (stopped || runningSession == null || state != CoreState.RUNNING) return;
        refuseUntilTheKeyIsAccepted();
        reconnect();
    }

    private void refuseUntilTheKeyIsAccepted() {
        state = CoreState.KEY_REJECTED;
        denyLogins(state.refusalMessageKey(), Collections.<String, String>emptyMap());
    }

    private void reconnect() {
        BackendConnector current = connector;
        if (current != null && current.isActive()) return;
        BackendSession session = runningSession;
        BackendSource connecting = source;
        StartupRequest request = startupRequest;
        if (session == null || connecting == null || request == null) return;
        StartupCall repeatedStartup = configuredKeyCall(connecting, session.getConnections(),
                request.withServerInstanceId(session.serverInstanceId()));
        BackendConnector started = new BackendConnector(repeatedStartup, connecting.rejectedCredentialsRemedy(), logger,
                startup -> onMainThread(this::resume), retryDelaysMillis, this::onReconnectAttemptFailed, mismatchRetryMillis);
        connector = started;
        started.connect();
    }

    private synchronized void onReconnectAttemptFailed(Throwable failure) {
        if (failure instanceof VersionMismatchFailure) {
            onRefused((VersionMismatchFailure) failure);
        } else if (failure instanceof CredentialsRejectedException && !stopped && state == CoreState.INCOMPATIBLE) {
            stopFailureAnnouncer();
            shownMismatch = null;
            refuseUntilTheKeyIsAccepted();
        }
    }

    private boolean isReconnecting() {
        return state == CoreState.KEY_REJECTED || state == CoreState.INCOMPATIBLE;
    }

    private synchronized void resume() {
        BackendSession session = runningSession;
        if (stopped || session == null || !isReconnecting()) return;
        boolean refusedThisVersion = state == CoreState.INCOMPATIBLE;
        cancelConnector();
        state = CoreState.RUNNING;
        shownMismatch = null;
        stopFailureAnnouncer();
        allowLogins();
        if (refusedThisVersion) logger.info("The modl server accepts this plugin again.");
        selfUpdate.connected();
        session.getConnections().reportKeyAccepted();
    }

    private void onMainThread(Runnable task) {
        try {
            host.runOnMainThread(task);
        } catch (RuntimeException schedulerStopped) {
            logger.debug("A connection change was not scheduled because the plugin is stopping: " + schedulerStopped);
        }
    }

    private void announce(VersionMismatchFailure mismatch) {
        stopFailureAnnouncer();
        String remedy = remedyFor(mismatch);
        shownRemedy = remedy;
        failureAnnouncer = StartupFailureAnnouncer.start(logger, mismatch.reason(), remedy);
    }

    private String remedyFor(VersionMismatchFailure mismatch) {
        return selfUpdate.remedyFor(mismatch.compatibility()).orElseGet(mismatch::remedy);
    }

    private synchronized void onUpdateReportChanged() {
        VersionMismatchFailure shown = shownMismatch;
        if (stopped || state != CoreState.INCOMPATIBLE || shown == null || remedyFor(shown).equals(shownRemedy)) return;
        announce(shown);
    }

    private void failToStart(Throwable failure) {
        logger.warning("modl failed to start", failure);
        failClosed("modl failed to start (" + Throwables.describe(failure) + ").", checkErrorsRemedy());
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
            entrance.close(ChatText.literal(LoginEntrance.LOCALE_UNAVAILABLE_REFUSAL));
            logger.warning("The login message " + messageKey + " could not be loaded: " + Throwables.describe(unavailable));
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

    private static void nothingToStop() {
    }
}
