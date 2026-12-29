package gg.modl.minecraft.modded;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Slf4jPluginLogger;
import org.slf4j.LoggerFactory;

public final class ModdedConsole {
    private static final String SOURCE = "modl";

    public static final PluginLogger LOGGER = Slf4jPluginLogger.tagged(LoggerFactory.getLogger(SOURCE), SOURCE);

    private ModdedConsole() {
    }
}
