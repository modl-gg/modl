package gg.modl.minecraft.fabric;

import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FabricConsoleLogger implements PluginLogger {
    public static final FabricConsoleLogger CONSOLE = new FabricConsoleLogger(LoggerFactory.getLogger("modl"));

    private static final String SOURCE_TAG = "[modl] ";

    private final Logger logger;

    private FabricConsoleLogger(Logger logger) {
        this.logger = logger;
    }

    @Override
    public void info(String message) {
        logger.info(SOURCE_TAG + message);
    }

    @Override
    public void warning(String message) {
        logger.warn(SOURCE_TAG + message);
    }

    @Override
    public void severe(String message) {
        logger.error(SOURCE_TAG + message);
    }

    @Override
    public void debug(String message) {
        logger.debug(SOURCE_TAG + message);
    }

    @Override
    public void warning(String message, @Nullable Throwable throwable) {
        logger.warn(SOURCE_TAG + message, throwable);
    }
}
