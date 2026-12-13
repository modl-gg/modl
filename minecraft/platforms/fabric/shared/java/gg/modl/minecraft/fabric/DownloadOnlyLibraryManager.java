package gg.modl.minecraft.fabric;

import com.alessiodp.libby.LibraryManager;
import com.alessiodp.libby.logging.LogLevel;
import com.alessiodp.libby.logging.adapters.LogAdapter;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;

final class DownloadOnlyLibraryManager extends LibraryManager {
    DownloadOnlyLibraryManager(PluginLogger logger, Path dataFolder) {
        super(new PluginLogAdapter(logger), dataFolder, "lib");
    }

    @Override
    protected void addToClasspath(Path file) {
        throw new UnsupportedOperationException("The Fabric mod shades its libraries and never adds one to its class path");
    }

    private static final class PluginLogAdapter implements LogAdapter {
        private final PluginLogger logger;

        private PluginLogAdapter(PluginLogger logger) {
            this.logger = logger;
        }

        @Override
        public void log(LogLevel level, @Nullable String message) {
            log(level, message, null);
        }

        @Override
        public void log(LogLevel level, @Nullable String message, @Nullable Throwable throwable) {
            String text = message == null ? "" : message;
            switch (level) {
                case DEBUG -> logger.debug(text);
                case INFO -> logger.info(text);
                case WARN -> logger.warning(text, throwable);
                case ERROR -> logger.severe(throwable == null ? text : text + ": " + throwable);
            }
        }
    }
}
