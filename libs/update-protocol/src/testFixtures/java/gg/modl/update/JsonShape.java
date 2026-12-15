package gg.modl.update;

import org.jspecify.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class JsonShape {
    private JsonShape() {
    }

    static Set<String> of(String file, Map<String, ?> object) {
        Set<String> lines = new LinkedHashSet<>();
        for (Map.Entry<String, ?> entry : object.entrySet()) {
            walk(file, entry.getKey(), entry.getValue(), lines);
        }
        return lines;
    }

    private static void walk(String file, String path, @Nullable Object value, Set<String> lines) {
        lines.add(file + " " + path + " " + typeOf(value));
        if (value instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                walk(file, path + "." + entry.getKey(), entry.getValue(), lines);
            }
        } else if (value instanceof List) {
            for (Object element : (List<?>) value) {
                walk(file, path + "[]", element, lines);
            }
        }
    }

    private static String typeOf(@Nullable Object value) {
        if (value instanceof String) {
            return "text";
        }
        if (value instanceof Boolean) {
            return "flag";
        }
        if (value instanceof Number) {
            return "number";
        }
        if (value instanceof Map) {
            return "object";
        }
        if (value instanceof List) {
            return "array";
        }
        return "null";
    }
}
