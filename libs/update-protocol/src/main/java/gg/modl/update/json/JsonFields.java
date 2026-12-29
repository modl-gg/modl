package gg.modl.update.json;

import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class JsonFields {
    private final Map<String, Object> values;
    private final String source;

    public JsonFields(@Nullable Map<String, Object> values, String source) {
        this.values = values == null ? Collections.<String, Object>emptyMap() : values;
        this.source = source;
    }

    public Set<String> names() {
        return values.keySet();
    }

    public boolean has(String name) {
        return values.get(name) != null;
    }

    public Map<String, Object> except(Set<String> known) {
        Map<String, Object> rest = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            if (!known.contains(entry.getKey()) && entry.getValue() != null) {
                rest.put(entry.getKey(), entry.getValue());
            }
        }
        return rest;
    }

    public String text(String name) throws InvalidJsonFieldException {
        Object value = values.get(name);
        if (!(value instanceof String)) {
            throw invalid(name);
        }
        return (String) value;
    }

    public @Nullable String optionalText(String name) throws InvalidJsonFieldException {
        return has(name) ? text(name) : null;
    }

    public long number(String name) throws InvalidJsonFieldException {
        Object value = values.get(name);
        if (!(value instanceof Number)) {
            throw invalid(name);
        }
        if (value instanceof JsonNumber && !((JsonNumber) value).isExactLong()) {
            throw invalid(name);
        }
        return ((Number) value).longValue();
    }

    public int integer(String name) throws InvalidJsonFieldException {
        long value = number(name);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw invalid(name);
        }
        return (int) value;
    }

    public boolean flag(String name) throws InvalidJsonFieldException {
        Object value = values.get(name);
        if (!(value instanceof Boolean)) {
            throw invalid(name);
        }
        return (Boolean) value;
    }

    public boolean optionalFlag(String name, boolean fallback) throws InvalidJsonFieldException {
        return has(name) ? flag(name) : fallback;
    }

    public Instant instant(String name) throws InvalidJsonFieldException {
        try {
            return Instant.parse(text(name));
        } catch (DateTimeParseException e) {
            throw invalid(name);
        }
    }

    public @Nullable Instant optionalInstant(String name) throws InvalidJsonFieldException {
        return has(name) ? instant(name) : null;
    }

    public ReleaseVersion version(String name) throws InvalidJsonFieldException {
        ReleaseVersion version = ReleaseVersion.tryParse(text(name));
        if (version == null) {
            throw invalid(name);
        }
        return version;
    }

    public @Nullable ReleaseVersion optionalVersion(String name) throws InvalidJsonFieldException {
        return has(name) ? version(name) : null;
    }

    @SuppressWarnings("unchecked")
    public JsonFields object(String name) throws InvalidJsonFieldException {
        Object value = values.get(name);
        if (!(value instanceof Map)) {
            throw invalid(name);
        }
        return new JsonFields((Map<String, Object>) value, source + "." + name);
    }

    public @Nullable JsonFields optionalObject(String name) throws InvalidJsonFieldException {
        return has(name) ? object(name) : null;
    }

    @SuppressWarnings("unchecked")
    public List<JsonFields> optionalObjects(String name) throws InvalidJsonFieldException {
        List<JsonFields> objects = new ArrayList<JsonFields>();
        for (Object element : optionalList(name)) {
            if (!(element instanceof Map)) {
                throw invalid(name);
            }
            objects.add(new JsonFields((Map<String, Object>) element, source + "." + name + "[" + objects.size() + "]"));
        }
        return objects;
    }

    public List<String> optionalTexts(String name) throws InvalidJsonFieldException {
        List<String> texts = new ArrayList<String>();
        for (Object element : optionalList(name)) {
            if (!(element instanceof String)) {
                throw invalid(name);
            }
            texts.add((String) element);
        }
        return texts;
    }

    public <E extends Enum<E>> E constant(String name, Class<E> type) throws InvalidJsonFieldException {
        E constant = constantOrNull(name, type);
        if (constant == null) {
            throw invalid(name);
        }
        return constant;
    }

    public <E extends Enum<E>> E constantOr(String name, Class<E> type, E unknown) throws InvalidJsonFieldException {
        E constant = constantOrNull(name, type);
        return constant == null ? unknown : constant;
    }

    private <E extends Enum<E>> @Nullable E constantOrNull(String name, Class<E> type) throws InvalidJsonFieldException {
        String text = text(name);
        for (E constant : type.getEnumConstants()) {
            if (constant.name().equals(text)) {
                return constant;
            }
        }
        return null;
    }

    private List<?> optionalList(String name) throws InvalidJsonFieldException {
        Object value = values.get(name);
        if (value == null) {
            return Collections.emptyList();
        }
        if (!(value instanceof List)) {
            throw invalid(name);
        }
        return (List<?>) value;
    }

    private InvalidJsonFieldException invalid(String name) {
        return new InvalidJsonFieldException(source + " has a missing or invalid " + name);
    }
}
