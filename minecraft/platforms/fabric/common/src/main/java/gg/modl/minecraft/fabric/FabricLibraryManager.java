package gg.modl.minecraft.fabric;

import com.alessiodp.libby.LibraryManager;
import com.alessiodp.libby.logging.LogLevel;
import com.alessiodp.libby.logging.adapters.LogAdapter;
import gg.modl.minecraft.core.util.PluginLogger;
import net.fabricmc.loader.impl.launch.FabricLauncher;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;

final class FabricLibraryManager extends LibraryManager {
    private static final String LIBRARY_DIRECTORY = "lib";

    private final FabricLauncher launcher;

    private FabricLibraryManager(PluginLogger logger, Path dataFolder, FabricLauncher launcher) {
        super(new PluginLogAdapter(logger), dataFolder, LIBRARY_DIRECTORY);
        this.launcher = launcher;
    }

    static FabricLibraryManager create(PluginLogger logger, Path dataFolder) {
        return new FabricLibraryManager(logger, dataFolder, LoaderClassPath.require(FabricMods.versionOf(FabricModIds.LOADER)));
    }

    @Override
    protected void addToClasspath(Path file) {
        launcher.addToClassPath(file);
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
