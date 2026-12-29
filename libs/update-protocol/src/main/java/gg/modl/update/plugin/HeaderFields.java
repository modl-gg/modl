package gg.modl.update.plugin;

import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

final class HeaderFields {
    private static final Pattern NAME = Pattern.compile("[a-z]{1,16}");
    private static final Pattern VALUE = Pattern.compile("[A-Za-z0-9_.+>-]{1,64}");
    private static final Pattern UNSAFE = Pattern.compile("[^A-Za-z0-9_.+>-]");

    private final Map<String, String> values;

    private HeaderFields(Map<String, String> values) {
        this.values = values;
    }

    static @Nullable HeaderFields parse(@Nullable String header, int maxLength) {
        if (header == null || header.isEmpty() || header.length() > maxLength) {
            return null;
        }
        Map<String, String> values = new LinkedHashMap<String, String>();
        for (String field : header.split(";", -1)) {
            int separator = field.indexOf('=');
            if (separator < 0) {
                return null;
            }
            String name = field.substring(0, separator).trim();
            String value = field.substring(separator + 1).trim();
            if (!NAME.matcher(name).matches() || !VALUE.matcher(value).matches() || values.put(name, value) != null) {
                return null;
            }
        }
        return new HeaderFields(values);
    }

    @Nullable String text(String name) {
        return values.get(name);
    }

    @Nullable ReleaseVersion version(String name) {
        return ReleaseVersion.tryParse(values.get(name));
    }

    <E extends Enum<E>> @Nullable E constant(String name, Class<E> type, E unknown) {
        String text = values.get(name);
        if (text == null) {
            return null;
        }
        for (E constant : type.getEnumConstants()) {
            if (constant.name().equals(text)) {
                return constant;
            }
        }
        return unknown;
    }

    static String safeValue(String text) {
        String safe = UNSAFE.matcher(text).replaceAll("_");
        return safe.length() <= 64 ? safe : safe.substring(0, 64);
    }

    static final class Builder {
        private final StringBuilder header = new StringBuilder();

        Builder with(String name, @Nullable String value) {
            if (value != null && !value.isEmpty()) {
                if (header.length() > 0) {
                    header.append(';');
                }
                header.append(name).append('=').append(safeValue(value));
            }
            return this;
        }

        String build() {
            return header.toString();
        }
    }
}
