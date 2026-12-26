package gg.modl.minecraft.features.resource;

import gg.modl.minecraft.features.FeaturesResources;
import gg.modl.minecraft.core.config.yaml.CoreConfigBootstrap;
import gg.modl.minecraft.core.config.yaml.ManagedConfig;
import gg.modl.minecraft.core.config.YamlFiles;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;

public final class FeaturesYamlResource {

    private FeaturesYamlResource() {
    }

    public static void ensureDefaultFile(FeaturesResources resources, ManagedConfig config, PluginLogger logger) {
        Path externalFile = resources.getDataFolder().resolve(config.getFileName());
        if (!Files.exists(externalFile)) {
            resources.saveDefaultResource(config.getFileName());
        }

        CoreConfigBootstrap.apply(config, resources.getDataFolder(), logger);
    }

    public static Map<String, Object> loadMap(Path file) {
        return asStringKeyedMap(YamlFiles.read(file));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asStringKeyedMap(@Nullable Object loaded) {
        return loaded instanceof Map ? (Map<String, Object>) loaded : Collections.emptyMap();
    }
}
