package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.util.YamlValues;

import java.util.Collections;
import java.util.Map;

final class ConfiguredSection {
    private final String name;
    private final Map<String, Object> packaged;
    private final Map<String, Object> configured;

    private ConfiguredSection(String name, Map<String, Object> packaged, Map<String, Object> configured) {
        this.name = name;
        this.packaged = packaged;
        this.configured = configured;
    }

    static ConfiguredSection of(RuntimeConfigSource source, String name) {
        return new ConfiguredSection(name, PackagedConfig.section(name), source.rootSection(name));
    }

    static ConfiguredSection packaged(String name) {
        return new ConfiguredSection(name, PackagedConfig.section(name), Collections.emptyMap());
    }

    boolean bool(String path) {
        return YamlValues.coerceBoolean(YamlValues.nested(configured, path), packagedValue(path, Boolean.class));
    }

    String string(String path) {
        return YamlValues.coerceString(YamlValues.nested(configured, path), packagedValue(path, String.class));
    }

    int integer(String path) {
        return YamlValues.coerceInt(YamlValues.nested(configured, path), packagedValue(path, Number.class).intValue());
    }

    private <T> T packagedValue(String path, Class<T> type) {
        Object value = YamlValues.nested(packaged, path);
        if (!type.isInstance(value)) {
            throw new IllegalStateException("The plugin jar's config.yml has no " + type.getSimpleName() + " at " + name + "." + path);
        }
        return type.cast(value);
    }
}
