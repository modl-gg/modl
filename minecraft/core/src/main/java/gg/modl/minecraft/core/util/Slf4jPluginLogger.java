package gg.modl.minecraft.core.util;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

public final class Slf4jPluginLogger implements PluginLogger {
    private final Logger logger;
    private final String sourceTag;

    private Slf4jPluginLogger(Logger logger, String sourceTag) {
        this.logger = logger;
        this.sourceTag = sourceTag;
    }

    public static Slf4jPluginLogger untagged(Logger logger) {
        return new Slf4jPluginLogger(logger, "");
    }

    public static Slf4jPluginLogger tagged(Logger logger, String source) {
        return new Slf4jPluginLogger(logger, "[" + source + "] ");
    }

    @Override
    public void info(String message) {
        logger.info(sourceTag + message);
    }

    @Override
    public void warning(String message) {
        logger.warn(sourceTag + message);
    }

    @Override
    public void severe(String message) {
        logger.error(sourceTag + message);
    }

    @Override
    public void debug(String message) {
        logger.debug(sourceTag + message);
    }

    @Override
    public void warning(String message, @Nullable Throwable throwable) {
        logger.warn(sourceTag + message, throwable);
    }
}
