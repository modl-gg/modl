package gg.modl.minecraft.spigot;

import com.alessiodp.libby.BukkitLibraryManager;
import dev.simplix.cirrus.common.CirrusRegistration;
import dev.simplix.cirrus.spigot.CirrusSpigot;
import gg.modl.minecraft.api.http.request.StartupRequest;
import gg.modl.minecraft.core.boot.StartupFailure;
import gg.modl.minecraft.features.AbstractServerFeatures;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.member.MemberMode;
import gg.modl.minecraft.features.moderation.LocalModerationSink;
import gg.modl.minecraft.features.reporter.BackendTicketCreator;
import gg.modl.minecraft.features.reporter.TicketCreator;
import gg.modl.minecraft.features.statwipe.DirectStatWipeExecutor;
import gg.modl.minecraft.core.BackendServices;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.PluginConfiguration;
import gg.modl.minecraft.core.PluginLoader;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.boot.BackendSession;
import gg.modl.minecraft.core.boot.CoreAvailability;
import gg.modl.minecraft.core.boot.CoreBootstrap;
import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.PluginLifecycle;
import gg.modl.minecraft.core.boot.RunningNotice;
import gg.modl.minecraft.core.boot.RuntimeLibraryLoader;
import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.config.yaml.CoreConfigBootstrap;
import gg.modl.minecraft.core.connection.config.ConnectionConfig;
import gg.modl.minecraft.core.connection.config.ConnectionConfigException;
import gg.modl.minecraft.core.connection.DetectedForwarding;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.imports.sql.LoadedDriverLibraries;
import gg.modl.minecraft.core.login.LoginCheck;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.chat.ChatMessageCache;
import gg.modl.minecraft.core.replay.ReplayService;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.api.anticheat.ModlAnticheats;
import gg.modl.minecraft.features.reporter.hook.AnticheatRegistry;
import gg.modl.minecraft.spigot.boot.PolarHookLatch;
import gg.modl.minecraft.spigot.boot.SignedVelocityBootstrap;
import gg.modl.minecraft.spigot.boot.SpigotPluginHost;
import gg.modl.minecraft.spigot.boot.SpigotProxyForwarding;
import gg.modl.minecraft.spigot.command.DispatchFrames;
import gg.modl.minecraft.spigot.command.SignCommands;
import gg.modl.minecraft.spigot.features.ServerFeaturesComponent;
import gg.modl.minecraft.spigot.voice.SpigotVoice;
import gg.modl.minecraft.spigot.features.SpigotFeaturesResources;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;
import top.polar.api.loader.LoaderApi;

import java.nio.file.Paths;
import java.util.Optional;

public class SpigotPlugin extends JavaPlugin {
    private final CoreBootstrap core = CoreBootstrap.of(this::prepareCore, this::connectCore, this::stopCore);
    private final PolarHookLatch polarHooks = new PolarHookLatch();
    private final LoadedDriverLibraries driverLibraries = new LoadedDriverLibraries();
    private final PluginLogger pluginLogger = PluginLogger.fromJul(getLogger());
    private final SpigotPluginHost host = new SpigotPluginHost(this, this::getFile, pluginLogger);
    private final SpigotChat chat = SpigotChat.detect(pluginLogger);
    private final SpigotDisconnects disconnects = SpigotDisconnects.detect(pluginLogger);
    private final SignedVelocityBootstrap signedVelocityBootstrap = new SignedVelocityBootstrap(this, pluginLogger);
    private @Nullable PreparedCore preparedCore;
    private @Nullable MemberMode memberMode;
    private boolean polarLoaderAvailable = false;
    private ProxyForwarding proxyForwarding = ProxyForwarding.NONE;
    private @Nullable PluginLifecycle lifecycle;
    private @Nullable AnticheatRegistry anticheats;
    private @Nullable SignCommands signCommands;

    @Override
    public synchronized void onLoad() {
        DetectedForwarding detectedForwarding =
                SpigotProxyForwarding.detect(getServer(), Paths.get("").toAbsolutePath(), pluginLogger);
        proxyForwarding = detectedForwarding.kind();
        PluginLifecycle loaded = new PluginLifecycle(host, detectedForwarding);
        lifecycle = loaded;
        loaded.load(() -> {
            registerPolarLoaderCallback();
            RuntimeLibraryLoader libraries =
                    new RuntimeLibraryLoader(new BukkitLibraryManager(this), PlatformType.SPIGOT, getClass().getClassLoader());
            libraries.loadAll();
            driverLibraries.loaded(libraries);
        });
    }

    @Override
    public synchronized void onEnable() {
        PluginLifecycle loaded = loadedLifecycle();
        ConnectionConfig connectionConfig = loaded.config();
        boolean member = connectionConfig != null && connectionConfig.getMode().isMember();
        ConsoleInputNotice consoleInputNotice = member ? ConsoleInputNotice.SERVER_BEHIND_PROXY : ConsoleInputNotice.SERVER;
        signCommands = SignCommands.detect(this, DispatchFrames.probe(getServer(), pluginLogger, consoleInputNotice), pluginLogger);
        AnticheatRegistry registry = new AnticheatRegistry(
                ServerFeaturesComponent.anticheatIntegrations(this, polarLoaderAvailable), pluginLogger);
        anticheats = registry;
        getServer().getServicesManager().register(ModlAnticheats.class, registry.api(), this, ServicePriority.Normal);
        SpigotVoice.registerBridge(this, pluginLogger);
        if (member && connectionConfig != null) {
            enableMemberMode(loaded, connectionConfig);
            return;
        }
        getServer().getPluginManager().registerEvents(new SpigotLoginListener(loaded.entrance(), pluginLogger, disconnects), this);
        loaded.enable(startupRequest(), core);
    }

    private PluginLifecycle loadedLifecycle() {
        PluginLifecycle loaded = lifecycle;
        if (loaded == null) throw new IllegalStateException("modl was enabled before the server loaded it");
        return loaded;
    }

    private StartupRequest startupRequest() {
        return new StartupRequest(PluginInfo.VERSION, "SPIGOT", getServer().getVersion(), getServer().getMaxPlayers());
    }

    private void prepareCore(CoreAvailability availability) {
        CoreConfigBootstrap.updateRuntimeConfigs(getDataFolder().toPath(), pluginLogger);

        ServerFeaturesConfig featuresConfig = AbstractServerFeatures.loadConfig(new SpigotFeaturesResources(this),
                pluginLogger);
        SpigotPlatform platform = new SpigotPlatform(this, getLogger(), getDataFolder(),
                PluginConfiguration.configuredServerName(getDataFolder().toPath(), pluginLogger), proxyForwarding,
                chat, disconnects, signCommands());
        PluginLoader loader = PluginLoader.create(platform, getDataFolder().toPath(), new ChatMessageCache(),
                availability, driverLibraries, getConfig().getBoolean("debug", false),
                getConfig().getBoolean("server.query_mojang", false));
        SpigotChatListener chatListener = new SpigotChatListener(loader.getChatService(),
                loader.getCommandInterceptService(), chat, Bukkit::getPlayer);
        preparedCore = new PreparedCore(loader, platform, featuresConfig, chatListener);
        getServer().getPluginManager().registerEvents(chatListener, this);
    }

    private LoginCheck connectCore(BackendSession session) {
        PreparedCore prepared = preparedCore;
        if (prepared == null) throw new IllegalStateException("the core connected before it was prepared");
        BackendServices backend = prepared.loader.connect(session, services -> enableCoreServices(prepared, session, services));
        getLogger().info(RunningNotice.of("Spigot"));
        return backend.getLoginCheck();
    }

    private void stopCore() {
        PreparedCore prepared = preparedCore;
        preparedCore = null;
        if (prepared == null) return;
        prepared.loader.shutdown();
        HandlerList.unregisterAll(prepared.chatListener);
    }

    private void enableMemberMode(PluginLifecycle connectionSource, ConnectionConfig connectionConfig) {
        try {
            signedVelocityBootstrap.init(proxyForwarding);
            ServerFeaturesConfig featuresConfig = AbstractServerFeatures.loadConfig(new SpigotFeaturesResources(this),
                    pluginLogger);
            memberMode = MemberMode.<ServerFeaturesComponent>starting()
                    .features(new ServerFeaturesComponent(this, featuresConfig, pluginLogger, anticheats(), chat, signCommands()))
                    .platformType(PlatformType.SPIGOT)
                    .config(connectionConfig)
                    .configPath(connectionSource.configPath())
                    .selfUpdate(connectionSource.selfUpdate())
                    .request(startupRequest())
                    .logger(pluginLogger)
                    .debug(getConfig().getBoolean("debug", false))
                    .lifecycle(polarHooks)
                    .reloadedRemoteSettings(() -> connectionSource.reloadConnectionConfig().getRemote())
                    .apiKeyOnDisk(connectionSource::configuredRemoteApiKey)
                    .enable();
            getLogger().info(RunningNotice.behindProxy("Spigot"));
        } catch (ConnectionConfigException invalid) {
            pluginLogger.severe(invalid.getMessage());
            connectionSource.selfUpdate().startFailed(MemberMode.failedToStart(invalid));
        } catch (RuntimeException | LinkageError failure) {
            pluginLogger.warning("modl failed to start in behind-proxy mode", failure);
            Optional<StartupFailure> packetEvents = host.failedPacketEvents();
            packetEvents.ifPresent(cause -> pluginLogger.severe(cause.getReason() + " " + cause.getRemedy()));
            connectionSource.selfUpdate().startFailed(packetEvents.orElseGet(() -> MemberMode.failedToStart(failure)));
        }
    }

    private void enableCoreServices(PreparedCore prepared, BackendSession session, BackendServices backend) {
        PluginLoader loader = prepared.loader;
        SpigotPlatform platform = prepared.platform;
        CirrusRegistration menus = new CirrusSpigot(this).init();
        backend.onShutdown("stop the menu library", menus::close);

        HttpClientHolder httpClientHolder = loader.getHttpClientHolder();
        TicketCreator ticketCreator = BackendTicketCreator.standalone(pluginLogger, httpClientHolder::getClient);
        ServerFeaturesComponent features = new ServerFeaturesComponent(this, prepared.featuresConfig, pluginLogger,
                anticheats(), chat, signCommands());
        backend.onShutdown("disable the server features", features::disable);
        features.enableStandalone(ticketCreator, loader.getLocalMemberActionSender(), platform::getServerName,
                loader.getLocaleManager(), loader.getVoiceMuteRoster(), loader.getPanelUrl()::known,
                httpClientHolder::getClient);
        features.uploadEvidenceTo(session.getConnections());
        LocalModerationSink moderationSink = LocalModerationSink.attach(features.getModerationReconciler(),
                loader.getModerationPublisher());
        backend.onShutdown("stop feeding the moderation state to the server features", moderationSink::detach);
        String serverName = platform.getServerName();

        PluginServices services = PluginServices.get();
        ReplayService replayService = features.getReplayService();
        if (replayService != null) {
            services.setReplayService(replayService);
            backend.onShutdown("forget the replay service", () -> services.setReplayService(null));
        }
        services.setVoiceCaptureService(features.voiceCaptureService());
        backend.onShutdown("forget the voice capture service", () -> services.setVoiceCaptureService(null));
        backend.answerVoiceCapturesWith(features.hostedVoiceCaptures());
        backend.getFeatureSettings().bind(features);
        backend.onShutdown("stop applying the panel's replay settings", backend.getFeatureSettings()::unbind);

        DirectStatWipeExecutor directExecutor = new DirectStatWipeExecutor(features, serverName, pluginLogger);
        backend.getSyncService().setStatWipeExecutor(directExecutor);

        SpigotListener listener = new SpigotListener(backend.getPlayerSessionService(), platform.getLogger());
        getServer().getPluginManager().registerEvents(listener, this);
        backend.onShutdown("unregister the player listener", () -> HandlerList.unregisterAll(listener));
        RanCommandListener ranCommands = new RanCommandListener(loader.getChatCommandLogService(), platform::getServerName);
        getServer().getPluginManager().registerEvents(ranCommands, this);
        backend.onShutdown("unregister the command log listener", () -> HandlerList.unregisterAll(ranCommands));
        DeliveredChatListener deliveredChat = DeliveredChatListener.register(this, loader.getChatService(),
                platform::getServerName);
        backend.onShutdown("unregister the delivered chat listener", () -> HandlerList.unregisterAll(deliveredChat));

        backend.onShutdown("stop hooking Polar", polarHooks::stopped);
        polarHooks.started(features);
    }

    @Override
    public synchronized void onDisable() {
        signedVelocityBootstrap.shutdown();
        PluginLifecycle loaded = lifecycle;
        lifecycle = null;
        if (loaded != null) loaded.shutdown();
        stopMemberMode();
        AnticheatRegistry registry = anticheats;
        anticheats = null;
        if (registry != null) {
            getServer().getServicesManager().unregister(ModlAnticheats.class, registry.api());
            registry.disable();
        }
    }

    private SignCommands signCommands() {
        SignCommands detected = signCommands;
        if (detected == null) throw new IllegalStateException("modl's sign command detection is used before enable");
        return detected;
    }

    private AnticheatRegistry anticheats() {
        AnticheatRegistry registry = anticheats;
        if (registry == null) throw new IllegalStateException("modl's anticheat registry is used before enable");
        return registry;
    }

    private void stopMemberMode() {
        MemberMode running = memberMode;
        memberMode = null;
        if (running != null) running.disable();
    }

    private void registerPolarLoaderCallback() {
        try {
            Class.forName("top.polar.api.loader.LoaderApi");
            polarLoaderAvailable = true;
            LoaderApi.registerEnableCallback(polarHooks::polarEnabled);
        } catch (ClassNotFoundException ignored) {}
    }

    private static final class PreparedCore {
        private final PluginLoader loader;
        private final SpigotPlatform platform;
        private final ServerFeaturesConfig featuresConfig;
        private final SpigotChatListener chatListener;

        private PreparedCore(PluginLoader loader, SpigotPlatform platform, ServerFeaturesConfig featuresConfig,
                             SpigotChatListener chatListener) {
            this.loader = loader;
            this.platform = platform;
            this.featuresConfig = featuresConfig;
            this.chatListener = chatListener;
        }
    }
}
