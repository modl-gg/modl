package gg.modl.minecraft.bungee;

import dev.simplix.cirrus.bungee.CirrusBungee;
import dev.simplix.cirrus.common.CirrusRegistration;
import gg.modl.minecraft.core.BackendServices;
import gg.modl.minecraft.core.PluginConfiguration;
import gg.modl.minecraft.core.PluginLoader;
import gg.modl.minecraft.core.boot.BackendSession;
import gg.modl.minecraft.core.boot.CoreAvailability;
import gg.modl.minecraft.core.boot.CoreBootstrap;
import gg.modl.minecraft.core.boot.RunningNotice;
import gg.modl.minecraft.core.config.RuntimeConfigSource;
import gg.modl.minecraft.core.config.yaml.CoreConfigBootstrap;
import gg.modl.minecraft.core.imports.sql.DriverLibraries;
import gg.modl.minecraft.core.login.LoginCheck;
import gg.modl.minecraft.core.packet.PacketInterceptionDecision;
import gg.modl.minecraft.core.packet.PacketInterceptionMode;
import gg.modl.minecraft.core.packet.PacketInterceptionPolicy;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.YamlValues;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import org.jspecify.annotations.Nullable;

import java.util.Map;

final class BungeeCore implements CoreBootstrap {
    private final Plugin plugin;
    private final PluginLogger pluginLogger;
    private final DriverLibraries driverLibraries;
    private final BungeeSkinResolver skins;
    private final BungeeChat chat;
    private @Nullable PreparedCore prepared;
    private @Nullable CirrusRegistration menus;

    BungeeCore(Plugin plugin, PluginLogger pluginLogger, DriverLibraries driverLibraries, BungeeSkinResolver skins,
               BungeeChat chat) {
        this.plugin = plugin;
        this.chat = chat;
        this.pluginLogger = pluginLogger;
        this.driverLibraries = driverLibraries;
        this.skins = skins;
    }

    @Override
    public void prepare(CoreAvailability availability) {
        CoreConfigBootstrap.updateRuntimeConfigs(plugin.getDataFolder().toPath(), pluginLogger);
        Map<String, Object> configuration = RuntimeConfigSource.readOrEmpty(plugin.getDataFolder().toPath()).root();
        boolean packetInterception = decidePacketInterception(configuration);
        if (packetInterception) menus = new CirrusBungee(plugin).init();

        BungeePlatform platform = new BungeePlatform(plugin, plugin.getLogger(), plugin.getDataFolder(),
                PluginConfiguration.configuredServerName(plugin.getDataFolder().toPath(), pluginLogger),
                packetInterception, skins, chat);
        PluginLoader loader = PluginLoader.create(platform, plugin.getDataFolder().toPath(), new ChatMessageCache(),
                availability, driverLibraries, YamlValues.nestedBool(configuration, "debug", false),
                YamlValues.nestedBool(configuration, "server.query_mojang", false));
        prepared = new PreparedCore(platform, loader);
    }

    @Override
    public LoginCheck connect(BackendSession session) {
        PreparedCore core = preparedCore();
        BackendServices backend = core.loader.connect(session, services -> enableCoreServices(core, services));
        plugin.getLogger().info(RunningNotice.of("BungeeCord"));
        return backend.getLoginCheck();
    }

    @Override
    public void stop() {
        PreparedCore core = prepared;
        prepared = null;
        if (core != null) core.loader.shutdown();
        CirrusRegistration registration = menus;
        menus = null;
        if (registration != null) registration.close();
    }

    private PreparedCore preparedCore() {
        PreparedCore core = prepared;
        if (core == null) throw new IllegalStateException("the modl core was connected before it was prepared");
        return core;
    }

    private void enableCoreServices(PreparedCore core, BackendServices backend) {
        PluginLoader loader = core.loader;
        registerListener(backend, new BungeeListener(core.platform, plugin, backend.getPlayerSessionService(),
                backend.getServerSwitchService()));

        registerListener(backend, new BungeeChatListener(loader.getChatService(), loader.getCommandInterceptService(),
                loader.getChatCommandLogService(), loader.getAsyncCommandExecutor(), loader.getLocaleManager(),
                plugin.getProxy(), chat, plugin.getProxy()::getPlayer));
        BungeeVoice.create(plugin, core.loader, core.platform, pluginLogger).ifPresent(voice -> {
            registerListener(backend, new BungeeVoice.Players(voice));
            voice.install(backend);
        });
    }

    private void registerListener(BackendServices backend, Listener listener) {
        plugin.getProxy().getPluginManager().registerListener(plugin, listener);
        backend.onShutdown("unregister the " + listener.getClass().getSimpleName(),
                () -> plugin.getProxy().getPluginManager().unregisterListener(listener));
    }

    private boolean decidePacketInterception(Map<String, Object> configuration) {
        PacketInterceptionDecision decision = PacketInterceptionPolicy.decide(
                PacketInterceptionMode.fromConfig(YamlValues.nested(configuration, PacketInterceptionPolicy.CONFIG_KEY), pluginLogger),
                pluginId -> plugin.getProxy().getPluginManager().getPlugins().stream()
                        .filter(installed -> installed.getDescription().getName().equalsIgnoreCase(pluginId))
                        .map(installed -> installed.getDescription().getVersion())
                        .findFirst()
                        .orElse(null));
        decision.report(pluginLogger);
        return decision.isEnabled();
    }

    private static final class PreparedCore {
        private final BungeePlatform platform;
        private final PluginLoader loader;

        private PreparedCore(BungeePlatform platform, PluginLoader loader) {
            this.platform = platform;
            this.loader = loader;
        }
    }
}
