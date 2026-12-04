package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.util.PluginLogger;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class RuntimeConfigSource {
    private static final String CONFIG_FILE = "config.yml";

    private final Map<String, Object> root;

    private RuntimeConfigSource(Map<String, Object> root) {
        this.root = immutableCopy(root);
    }

    public static RuntimeConfigSource load(Path dataFolder, PluginLogger logger) {
        try {
            return read(dataFolder);
        } catch (UnreadableConfigFile unreadable) {
            logger.warning(ConfigFileNotices.usingDefaults(unreadable));
            return empty();
        }
    }

    public static RuntimeConfigSource readOrEmpty(Path dataFolder) {
        try {
            return read(dataFolder);
        } catch (UnreadableConfigFile unreadable) {
            return empty();
        }
    }

    @SuppressWarnings("unchecked")
    static RuntimeConfigSource read(Path dataFolder) {
        Object parsed = YamlFiles.read(dataFolder.resolve(CONFIG_FILE));
        return parsed instanceof Map ? new RuntimeConfigSource((Map<String, Object>) parsed) : empty();
    }

    static RuntimeConfigSource empty() {
        return new RuntimeConfigSource(Collections.<String, Object>emptyMap());
    }

    public Map<String, Object> root() {
        return root;
    }

    public Map<String, Object> rootSection(String sectionName) {
        Object section = root.get(sectionName);
        if (section instanceof Map) return immutableStringKeyMap((Map<?, ?>) section);
        return Collections.emptyMap();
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
