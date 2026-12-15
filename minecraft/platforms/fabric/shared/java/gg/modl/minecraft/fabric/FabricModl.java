package gg.modl.minecraft.fabric;

import gg.modl.minecraft.core.BackendServices;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.PluginConfiguration;
import gg.modl.minecraft.core.PluginLoader;
import gg.modl.minecraft.core.boot.BackendSession;
import gg.modl.minecraft.core.boot.CoreAvailability;
import gg.modl.minecraft.core.boot.CoreBootstrap;
import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.RunningNotice;
import gg.modl.minecraft.core.config.RuntimeConfigSource;
import gg.modl.minecraft.core.config.yaml.CoreConfigBootstrap;
import gg.modl.minecraft.core.connection.ConnectionConfig;
import gg.modl.minecraft.core.connection.ConnectionConfigException;
import gg.modl.minecraft.core.connection.ServerPropertiesFile;
import gg.modl.minecraft.core.login.LoginCheck;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.util.YamlValues;
import gg.modl.minecraft.fabric.command.FabricCommands;
import gg.modl.minecraft.fabric.features.FabricFeaturesContext;
import gg.modl.minecraft.fabric.features.FabricFeaturesResources;
import gg.modl.minecraft.fabric.features.FabricServerCommands;
import gg.modl.minecraft.fabric.features.FabricServerFeatures;
import gg.modl.minecraft.fabric.menu.FabricMenus;
import gg.modl.minecraft.fabric.player.FabricPlayerEvents;
import gg.modl.minecraft.fabric.player.ProxyVerdictGuard;
import gg.modl.minecraft.features.AbstractServerFeatures;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.member.FeaturesLifecycle;
import gg.modl.minecraft.features.member.MemberMode;
import gg.modl.minecraft.features.moderation.LocalModerationSink;
import gg.modl.minecraft.features.reporter.BackendTicketCreator;
import gg.modl.minecraft.features.statwipe.DirectStatWipeExecutor;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

import java.util.Map;

final class FabricModl {
    private static final String PLATFORM_NAME = "Fabric";

    private final FabricStart start;
    private final FabricCommands commands;
    private final FabricServerCommands serverCommands = new FabricServerCommands();
    private final FabricMenus menus;
    private final @Nullable ConnectionConfig memberConfig;
    private @Nullable PreparedCore preparedCore;
    private @Nullable MemberMode memberMode;

    private FabricModl(FabricStart start, @Nullable ConnectionConfig memberConfig) {
        this.start = start;
        this.memberConfig = memberConfig;
        this.commands = new FabricCommands(start.server(), start.logger());
        this.menus = FabricMenus.detect(start.server(), start.logger());
    }

    static void member(FabricStart start, ConnectionConfig config) {
        registered(start, config);
    }

    private static FabricModl registered(FabricStart start, @Nullable ConnectionConfig memberConfig) {
        FabricModl modl = new FabricModl(start, memberConfig);
        FabricEvents.register(modl, start.server(), modl.commands, modl.serverCommands, modl.menus);
        return modl;
    }

    static CoreBootstrap core(FabricStart start) {
        return new Core(start);
    }

    void serverStarted(MinecraftServer started) {
        start.server().attach(started);
        menus.start();
        ConnectionConfig member = memberConfig;
        if (member != null) enableMemberMode(member);
    }

    void serverStopping() {
        stopMemberMode();
        menus.close();
        start.server().detach();
    }

    void serverTick() {
        start.server().tick();
        FabricServerFeatures.tick();
    }

    private void prepareCore(CoreAvailability availability) {
        CoreConfigBootstrap.updateRuntimeConfigs(start.dataFolder(), start.logger());
        Map<String, Object> configuration = RuntimeConfigSource.readOrEmpty(start.dataFolder()).root();
        ServerFeaturesConfig featuresConfig = loadFeaturesConfig();
        FabricPlatform platform = new FabricPlatform(start.server(), commands, menus, start.logger(), start.dataFolder().toFile(),
                PluginConfiguration.configuredServerName(start.dataFolder(), start.logger()), FabricStart.serverVersion(),
                ServerPropertiesFile.in(start.serverDirectory()).maxPlayers(), start.forwarding());
        PluginLoader loader = PluginLoader.create(platform, start.dataFolder(), new ChatMessageCache(), availability,
                start.driverLibraries(), YamlValues.nestedBool(configuration, "debug", false),
                YamlValues.nestedBool(configuration, "server.query_mojang", false));
        preparedCore = new PreparedCore(loader, platform, featuresConfig);
    }

    private LoginCheck connectCore(BackendSession session) {
        PreparedCore prepared = preparedCore;
        if (prepared == null) throw new IllegalStateException("the core connected before it was prepared");
        BackendServices backend = prepared.loader.connect(session, services -> enableCoreServices(prepared, services));
        start.logger().info(RunningNotice.of(PLATFORM_NAME));
        return backend.getLoginCheck();
    }

    private void stopCore() {
        PreparedCore prepared = preparedCore;
        preparedCore = null;
        if (prepared != null) prepared.loader.shutdown();
    }

    private void enableCoreServices(PreparedCore prepared, BackendServices backend) {
        PluginLoader loader = prepared.loader;
        FabricPlatform platform = prepared.platform;
        HttpClientHolder httpClientHolder = loader.getHttpClientHolder();
        FabricServerFeatures features = serverFeatures(prepared.featuresConfig);
        backend.onShutdown("disable the server features", features::disable);
        features.enableStandalone(BackendTicketCreator.standalone(start.logger(), httpClientHolder::getClient),
                loader.getLocalMemberActionSender(), platform::getServerName, loader.getLocaleManager());
        LocalModerationSink moderationSink = LocalModerationSink.attach(features.getModerationReconciler(),
                loader.getModerationPublisher());
        backend.onShutdown("stop feeding the moderation state to the server features", moderationSink::detach);
        backend.getFeatureSettings().bind(features);
        backend.onShutdown("stop applying the panel's feature settings", backend.getFeatureSettings()::unbind);
        backend.getSyncService().setStatWipeExecutor(new DirectStatWipeExecutor(features, platform.getServerName(), start.logger()));
        Runnable stopPlayerEvents = FabricPlayerEvents.activate(backend.getPlayerSessionService(), loader.getChatService(),
                loader.getCommandInterceptService(), loader.getChatCommandLogService(), platform::getServerName, start.logger());
        backend.onShutdown("stop handling player events", stopPlayerEvents);
    }

    private void enableMemberMode(ConnectionConfig config) {
        try {
            ServerFeaturesConfig featuresConfig = loadFeaturesConfig();
            Map<String, Object> configuration = RuntimeConfigSource.readOrEmpty(start.dataFolder()).root();
            ProxyVerdictGuard.activate(start.forwarding());
            memberMode = MemberMode.<FabricServerFeatures>starting()
                    .features(serverFeatures(featuresConfig))
                    .platformType(PlatformType.FABRIC)
                    .config(config)
                    .configPath(start.lifecycle().configPath())
                    .request(start.startupRequest())
                    .logger(start.logger())
                    .debug(YamlValues.nestedBool(configuration, "debug", false))
                    .lifecycle(FeaturesLifecycle.<FabricServerFeatures>none())
                    .reloadedRemoteSettings(() -> start.lifecycle().reloadConnectionConfig().getRemote())
                    .enable();
            start.logger().info(RunningNotice.behindProxy(PLATFORM_NAME));
        } catch (ConnectionConfigException invalid) {
            start.logger().severe(invalid.getMessage());
        } catch (RuntimeException | LinkageError failure) {
            start.logger().warning("modl failed to start in behind-proxy mode", failure);
        }
    }

    private ServerFeaturesConfig loadFeaturesConfig() {
        return AbstractServerFeatures.loadConfig(new FabricFeaturesResources(start.dataFolder()), start.logger());
    }

    private FabricServerFeatures serverFeatures(ServerFeaturesConfig featuresConfig) {
        return new FabricServerFeatures(new FabricFeaturesContext(start.server(), start.dataFolder(), start.logger()), featuresConfig,
                start.logger(), serverCommands);
    }

    private void stopMemberMode() {
        ProxyVerdictGuard.deactivate();
        MemberMode running = memberMode;
        memberMode = null;
        if (running != null) running.disable();
    }

    private static final class PreparedCore {
        private final PluginLoader loader;
        private final FabricPlatform platform;
        private final ServerFeaturesConfig featuresConfig;

        private PreparedCore(PluginLoader loader, FabricPlatform platform, ServerFeaturesConfig featuresConfig) {
            this.loader = loader;
            this.platform = platform;
            this.featuresConfig = featuresConfig;
        }
    }

    private static final class Core implements CoreBootstrap {
        private final FabricStart start;
        private @Nullable FabricModl modl;

        private Core(FabricStart start) {
            this.start = start;
        }

        @Override
        public void prepare(CoreAvailability availability) {
            FabricModl prepared = registered(start, null);
            modl = prepared;
            prepared.prepareCore(availability);
        }

        @Override
        public LoginCheck connect(BackendSession session) {
            FabricModl prepared = modl;
            if (prepared == null) throw new IllegalStateException("the core connected before it was prepared");
            return prepared.connectCore(session);
        }

        @Override
        public void stop() {
            FabricModl prepared = modl;
            if (prepared != null) prepared.stopCore();
        }
    }
}
