package gg.modl.minecraft.core.config.yaml;

import gg.modl.minecraft.core.util.YamlValues;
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
            return loaded instanceof Map ? YamlValues.stringKeyed((Map<?, ?>) loaded) : null;
        } catch (RuntimeException unreadable) {
            return null;
        }
    }
}
