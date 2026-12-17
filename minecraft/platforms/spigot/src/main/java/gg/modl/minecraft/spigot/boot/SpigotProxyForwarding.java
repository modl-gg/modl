package gg.modl.minecraft.spigot.boot;

import gg.modl.minecraft.core.connection.DetectedForwarding;
import gg.modl.minecraft.core.connection.ForwardingSetting;
import gg.modl.minecraft.core.connection.ProxyForwardingDetector;
import gg.modl.minecraft.core.util.PluginLogger;
import org.bukkit.Server;
import org.bukkit.configuration.ConfigurationSection;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.nio.file.Path;

public final class SpigotProxyForwarding {
    private static final String PAPER_SPIGOT_CONFIG_METHOD = "getSpigotConfig";
    private static final String SPIGOT_CONFIG_METHOD = "getConfig";
    private static final String PAPER_CONFIG_METHOD = "getPaperConfig";
    private static final ForwardingSetting[] PAPER_CONFIG_SETTINGS =
            {ForwardingSetting.PAPER_VELOCITY, ForwardingSetting.LEGACY_PAPER_VELOCITY, ForwardingSetting.PAPER_BUNGEECORD};
    private static final ForwardingSetting SPIGOT_CONFIG_BUNGEECORD_SETTING = ForwardingSetting.SPIGOT_BUNGEECORD;

    private SpigotProxyForwarding() {
    }

    public static DetectedForwarding detect(Server server, Path serverRoot, PluginLogger logger) {
        DetectedForwarding fromServer = fromServerConfiguration(server, logger);
        return fromServer != null ? fromServer : new ProxyForwardingDetector(serverRoot).detect();
    }

    private static @Nullable DetectedForwarding fromServerConfiguration(Server server, PluginLogger logger) {
        Server.Spigot spigot;
        try {
            spigot = server.spigot();
        } catch (RuntimeException | LinkageError notSpigot) {
            return null;
        }
        return fromServerApi(spigot, Server.Spigot.class, logger);
    }

    static @Nullable DetectedForwarding fromServerApi(Object spigot, Class<?> spigotApiType, PluginLogger logger) {
        DetectedForwarding paper = paperConfigForwarding(spigot, spigotApiType, logger);
        if (paper == null) return null;
        if (paper.isEnabled()) return paper;
        ConfigurationSection spigotConfig = spigotConfig(spigot, spigotApiType, logger);
        if (spigotConfig == null) return null;
        return spigotConfig.getBoolean(SPIGOT_CONFIG_BUNGEECORD_SETTING.key())
                ? DetectedForwarding.by(SPIGOT_CONFIG_BUNGEECORD_SETTING)
                : DetectedForwarding.none();
    }

    static @Nullable DetectedForwarding paperConfigForwarding(Object spigot, Class<?> spigotApiType, PluginLogger logger) {
        Method paperConfigAccessor = accessor(spigotApiType, PAPER_CONFIG_METHOD);
        if (paperConfigAccessor == null) return DetectedForwarding.none();
        ConfigurationSection paperConfig = read(paperConfigAccessor, spigot, logger);
        if (paperConfig == null) return null;
        for (ForwardingSetting setting : PAPER_CONFIG_SETTINGS) {
            if (paperConfig.getBoolean(setting.key())) return DetectedForwarding.by(setting);
        }
        return DetectedForwarding.none();
    }

    private static @Nullable ConfigurationSection spigotConfig(Object spigot, Class<?> spigotApiType, PluginLogger logger) {
        Method paperSpigotConfigAccessor = accessor(spigotApiType, PAPER_SPIGOT_CONFIG_METHOD);
        Method accessor = paperSpigotConfigAccessor != null
                ? paperSpigotConfigAccessor
                : accessor(spigotApiType, SPIGOT_CONFIG_METHOD);
        return accessor == null ? null : read(accessor, spigot, logger);
    }

    private static @Nullable Method accessor(Class<?> spigotApiType, String name) {
        try {
            return spigotApiType.getMethod(name);
        } catch (NoSuchMethodException absent) {
            return null;
        }
    }

    private static @Nullable ConfigurationSection read(Method accessor, Object spigot, PluginLogger logger) {
        Object config;
        try {
            config = accessor.invoke(spigot);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unreadable) {
            logger.debug("Could not read " + accessor.getName() + " through the server API, reading the config files "
                    + "instead: " + unreadable);
            return null;
        }
        return config instanceof ConfigurationSection ? (ConfigurationSection) config : null;
    }
}
