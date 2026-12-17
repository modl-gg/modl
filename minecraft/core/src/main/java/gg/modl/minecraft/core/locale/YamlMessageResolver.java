package gg.modl.minecraft.core.locale;

import org.jspecify.annotations.Nullable;

import java.util.Map;

public final class YamlMessageResolver {

    @SuppressWarnings("unchecked")
    public @Nullable Object lookup(Map<String, Object> root, String path) {
        Object current = root;
        for (String key : path.split("\\.")) {
            if (!(current instanceof Map)) return null;
            current = ((Map<String, Object>) current).get(key);
        }
        return current;
    }
}
