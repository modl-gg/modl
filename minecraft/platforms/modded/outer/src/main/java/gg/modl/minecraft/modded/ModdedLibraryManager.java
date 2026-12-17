package gg.modl.minecraft.modded;

import com.alessiodp.libby.LibraryManager;
import com.alessiodp.libby.logging.LogLevel;
import com.alessiodp.libby.logging.adapters.LogAdapter;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;

public final class ModdedLibraryManager extends LibraryManager {
    private static final String LIBRARY_DIRECTORY = "lib";

    private final ClassPath classPath;

    public ModdedLibraryManager(PluginLogger logger, Path dataFolder, ClassPath classPath) {
        super(new PluginLogAdapter(logger), dataFolder, LIBRARY_DIRECTORY);
        this.classPath = classPath;
    }

    @Override
    protected void addToClasspath(Path file) {
        classPath.add(file);
    }

    public interface ClassPath {
        void add(Path library);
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
