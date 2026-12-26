package gg.modl.minecraft.core.config.yaml;

import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.Yaml;

import java.util.LinkedHashMap;
import java.util.Map;

final class YamlMappings {
    private YamlMappings() {
    }

    static @Nullable Map<String, Object> load(String text) {
        try {
            Object loaded = new Yaml().load(text);
            if (loaded == null) return new LinkedHashMap<>();
            return loaded instanceof Map ? stringKeyed((Map<?, ?>) loaded) : null;
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    static Map<String, Object> stringKeyed(Map<?, ?> source) {
        Map<String, Object> converted = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            converted.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return converted;
    }
}
