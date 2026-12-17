package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.util.PluginLogger;

import java.util.logging.Logger;

public final class TestChats {
    private static final PluginLogger LOGGER = PluginLogger.fromJul(Logger.getLogger(TestChats.class.getName()));

    private TestChats() {
    }

    public static SpigotChat chat() {
        return SpigotChat.detect(LOGGER);
    }

    public static SpigotDisconnects disconnects() {
        return SpigotDisconnects.detect(LOGGER);
    }
}
