package gg.modl.minecraft.core.util;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class YamlValues {
    private YamlValues() {
    }

    public static Map<String, Object> stringKeyed(Map<?, ?> source) {
        Map<String, Object> converted = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            converted.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return converted;
    }

    public static @Nullable Object nested(Map<?, ?> map, String path) {
        Object current = map;
        for (String part : path.split("\\.")) {
            if (current instanceof Map<?, ?>) current = ((Map<?, ?>) current).get(part);
            else return null;
        }
        return current;
    }

    public static boolean nestedBool(Map<?, ?> map, String path, boolean fallback) {
        return coerceBoolean(nested(map, path), fallback);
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

    public static @Nullable Integer coerceInt(@Nullable Object value) {
        if (value instanceof Number) return ((Number) value).intValue();
        if (!(value instanceof String)) return null;
        try {
            return Integer.valueOf(((String) value).trim());
        } catch (NumberFormatException notWhole) {
            return null;
        }
    }

    public static int coerceInt(@Nullable Object value, int fallback) {
        Integer number = coerceInt(value);
        return number != null ? number : fallback;
    }

    public static @Nullable Boolean coerceBoolean(@Nullable Object value) {
        if (value instanceof Boolean) return (Boolean) value;
        if (value == null) return null;
        switch (String.valueOf(value).trim().toLowerCase(Locale.ROOT)) {
            case "true":
            case "yes":
            case "on":
            case "1":
                return true;
            case "false":
            case "no":
            case "off":
            case "0":
                return false;
            default:
                return null;
        }
    }

    public static boolean coerceBoolean(@Nullable Object value, boolean fallback) {
        Boolean switched = coerceBoolean(value);
        return switched != null ? switched : fallback;
    }
}
