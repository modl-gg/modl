package gg.modl.minecraft.fabric;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Slf4jPluginLogger;
import org.slf4j.LoggerFactory;

public final class FabricConsole {
    private static final String SOURCE = "modl";

    public static final PluginLogger LOGGER = Slf4jPluginLogger.tagged(LoggerFactory.getLogger(SOURCE), SOURCE);

    private FabricConsole() {
    }
}
