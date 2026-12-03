package gg.modl.minecraft.core.util;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class YamlValues {
    private YamlValues() {
    }

    public static String asString(@Nullable Object value, String def) {
        return value instanceof String ? (String) value : def;
    }

    public static int asInt(@Nullable Object value, int def) {
        return value instanceof Number ? ((Number) value).intValue() : def;
    }

    public static boolean asBoolean(@Nullable Object value, boolean def) {
        return value instanceof Boolean ? (Boolean) value : def;
    }

    public static @Nullable Object nested(Map<?, ?> map, String path) {
        Object current = map;
        for (String part : path.split("\\.")) {
            if (current instanceof Map<?, ?>) current = ((Map<?, ?>) current).get(part);
            else return null;
        }
        return current;
    }

    public static String nestedString(Map<?, ?> map, String path, String def) {
        return asString(nested(map, path), def);
    }

    public static int nestedInt(Map<?, ?> map, String path, int def) {
        return asInt(nested(map, path), def);
    }

    public static boolean nestedBool(Map<?, ?> map, String path, boolean def) {
        return asBoolean(nested(map, path), def);
    }

    public static int toInt(@Nullable Object value, int def) {
        if (value instanceof Number) return ((Number) value).intValue();
        if (value instanceof String) {
            try {
                return Integer.parseInt((String) value);
            } catch (NumberFormatException ignored) {
                return def;
            }
        }
        return def;
    }

    public static boolean toBoolean(@Nullable Object value, boolean def) {
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof String) return Boolean.parseBoolean((String) value);
        return def;
    }

    public static String coerceString(@Nullable Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    public static List<String> coerceStringList(@Nullable Object value) {
        List<String> lines = new ArrayList<>();
        if (!(value instanceof List<?>)) return lines;
        for (Object element : (List<?>) value) {
            lines.add(coerceString(element, ""));
        }
        return lines;
    }

    public static boolean coerceBoolean(@Nullable Object value, boolean fallback) {
        if (value instanceof Boolean) return (Boolean) value;
        if (value == null) return fallback;
        String s = String.valueOf(value).trim();
        if (s.equalsIgnoreCase("true") || s.equals("1") || s.equalsIgnoreCase("yes") || s.equalsIgnoreCase("on")) return true;
        if (s.equalsIgnoreCase("false") || s.equals("0") || s.equalsIgnoreCase("no") || s.equalsIgnoreCase("off")) return false;
        return fallback;
    }
}
