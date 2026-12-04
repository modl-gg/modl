package gg.modl.minecraft.core.config.yaml;

import gg.modl.minecraft.core.util.PluginLogger;

import java.nio.file.Path;

public final class CoreConfigBootstrap {
    private CoreConfigBootstrap() {
    }

    public static void updateRuntimeConfigs(Path dataFolder, PluginLogger logger) {
        apply(CoreManagedConfigs.CONFIG, dataFolder, logger);
    }

    public static void apply(ManagedConfig config, Path dataFolder, PluginLogger logger) {
        ConfigUpdate update = ConfigUpdater.update(config, dataFolder, logger);
        if (!update.getAddedPaths().isEmpty()) {
            logger.info("[config] Added " + update.getAddedPaths().size() + " new option(s) to "
                    + config.getFileName() + ": " + String.join(", ", update.getAddedPaths()));
        }
    }
}
