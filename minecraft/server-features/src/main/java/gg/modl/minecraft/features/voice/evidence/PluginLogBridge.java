package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.core.util.PluginLogger;

import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

final class PluginLogBridge extends Handler {
    private final PluginLogger target;

    private PluginLogBridge(PluginLogger target) {
        this.target = target;
    }

    static Logger of(PluginLogger target) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.ALL);
        logger.addHandler(new PluginLogBridge(target));
        return logger;
    }

    @Override
    public void publish(LogRecord record) {
        String message = record.getMessage();
        if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
            target.warning(message, record.getThrown());
        } else {
            target.debug(record.getThrown() == null ? message : message + ": " + record.getThrown());
        }
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() {
    }
}
