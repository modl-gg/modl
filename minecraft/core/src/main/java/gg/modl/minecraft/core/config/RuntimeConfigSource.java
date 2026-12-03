package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.util.PluginLogger;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class RuntimeConfigSource {

    private final Map<String, Object> root;

    private RuntimeConfigSource(Map<String, Object> root) {
        this.root = immutableCopy(root);
    }

    public static RuntimeConfigSource load(Path dataFolder, PluginLogger logger) {
        return new RuntimeConfigSource(readConfigYml(dataFolder, logger));
    }

    public Map<String, Object> root() {
        return root;
    }

    public Map<String, Object> rootSection(String sectionName) {
        Object section = root.get(sectionName);
        if (section instanceof Map) return immutableStringKeyMap((Map<?, ?>) section);
        return Collections.emptyMap();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readConfigYml(Path dataFolder, PluginLogger logger) {
        try {
            Path configFile = dataFolder.resolve("config.yml");
            if (!Files.exists(configFile)) return Collections.emptyMap();
            try (InputStream inputStream = Files.newInputStream(configFile)) {
                Map<String, Object> config = new Yaml().load(inputStream);
                return config != null ? config : Collections.emptyMap();
            }
        } catch (Exception e) {
            logger.warning("Failed to read config.yml: " + e.getMessage());
            return Collections.emptyMap();
        }
    }

    private static Map<String, Object> immutableStringKeyMap(Map<?, ?> source) {
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            copy.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return Collections.unmodifiableMap(copy);
    }

    private static Map<String, Object> immutableCopy(Map<String, Object> source) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(source));
    }
}
