package gg.modl.minecraft.core.locale;

import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

public final class YamlMergeUtil {
    private static final String ROOT = "";

    private YamlMergeUtil() {}

    public static Map<String, Object> deepMerge(Map<String, Object> defaults, Map<String, Object> overrides,
                                                Consumer<String> rejected) {
        return merge(ROOT, defaults, overrides, rejected);
    }

    private static Map<String, Object> merge(String parent, Map<String, Object> defaults, Map<?, ?> overrides,
                                             Consumer<String> rejected) {
        Map<String, Object> merged = new LinkedHashMap<>(defaults);
        for (Map.Entry<?, ?> entry : overrides.entrySet()) {
            String key = String.valueOf(entry.getKey());
            Object override = entry.getValue();
            if (override == null) continue;
            merged.put(key, mergedValue(parent + key, merged.get(key), override, rejected));
        }
        return merged;
    }

    @SuppressWarnings("unchecked")
    private static Object mergedValue(String path, @Nullable Object bundled, Object override, Consumer<String> rejected) {
        if (bundled == null) return override;
        boolean section = bundled instanceof Map;
        if (section != override instanceof Map) {
            rejected.accept(path);
            return bundled;
        }
        return section ? merge(path + ".", (Map<String, Object>) bundled, (Map<?, ?>) override, rejected) : override;
    }
}
