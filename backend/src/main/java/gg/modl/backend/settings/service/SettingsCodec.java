package gg.modl.backend.settings.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

public final class SettingsCodec<T> {
    private static final Logger log = LoggerFactory.getLogger(SettingsCodec.class);
    private static final String SETTINGS_SUFFIX = "Settings";
    private static final JsonMapper DOCUMENT_MAPPER = JsonMapper.builder()
        .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .build();
    private static final JavaType DOCUMENT_TYPE =
        DOCUMENT_MAPPER.getTypeFactory().constructMapType(Map.class, String.class, Object.class);

    private final JavaType type;
    private final Supplier<T> defaults;
    private final UnaryOperator<Object> completion;

    private SettingsCodec(JavaType type, Supplier<T> defaults, UnaryOperator<Object> completion) {
        this.type = type;
        this.defaults = defaults;
        this.completion = completion;
    }

    public static <T> SettingsCodec<T> of(Class<T> type, Supplier<T> defaults) {
        return new SettingsCodec<>(DOCUMENT_MAPPER.getTypeFactory().constructType(type), defaults, UnaryOperator.identity());
    }

    public static <T> SettingsCodec<T> of(TypeReference<T> type, Supplier<T> defaults) {
        return new SettingsCodec<>(DOCUMENT_MAPPER.getTypeFactory().constructType(type), defaults, UnaryOperator.identity());
    }

    public static <T> SettingsCodec<T> withDefaults(Class<T> type, Supplier<T> defaults) {
        return new SettingsCodec<>(DOCUMENT_MAPPER.getTypeFactory().constructType(type), defaults,
            data -> data instanceof Map<?, ?> stored ? overDefaults(toDocument(defaults.get()), documentOf(stored)) : data);
    }

    public static Map<String, Object> toDocument(Object value) {
        return DOCUMENT_MAPPER.convertValue(value, DOCUMENT_TYPE);
    }

    static int encodedBytes(Object value) {
        return DOCUMENT_MAPPER.writeValueAsBytes(value).length;
    }

    public T decode(@Nullable Object data) {
        if (data == null || isEmptyDocument(data)) {
            return defaults.get();
        }
        try {
            return DOCUMENT_MAPPER.convertValue(completion.apply(data), type);
        } catch (JacksonException exception) {
            announceUnreadable(exception);
            return defaults.get();
        }
    }

    public T decodeForWrite(@Nullable Object data) {
        if (data == null || isEmptyDocument(data)) {
            return defaults.get();
        }
        try {
            return DOCUMENT_MAPPER.convertValue(completion.apply(data), type);
        } catch (JacksonException exception) {
            announceUnreadable(exception);
            throw new UnreadableSettingsException(settingsName());
        }
    }

    private static Map<String, Object> overDefaults(Map<String, Object> defaults, Map<String, Object> stored) {
        Map<String, Object> merged = new LinkedHashMap<>(defaults);
        stored.forEach((key, value) -> merged.put(key, storedOverDefault(merged.get(key), value)));
        return merged;
    }

    private static @Nullable Object storedOverDefault(@Nullable Object defaultValue, @Nullable Object storedValue) {
        if (defaultValue instanceof Map<?, ?> defaultFields && storedValue instanceof Map<?, ?> storedFields) {
            return overDefaults(documentOf(defaultFields), documentOf(storedFields));
        }
        return storedValue;
    }

    private static Map<String, Object> documentOf(Map<?, ?> fields) {
        Map<String, Object> document = new LinkedHashMap<>();
        fields.forEach((key, value) -> document.put(String.valueOf(key), value));
        return document;
    }

    private static boolean isEmptyDocument(Object data) {
        return data instanceof Map<?, ?> map && map.isEmpty();
    }

    private void announceUnreadable(JacksonException exception) {
        if (UnreadableSettingsNotice.announceOnce(type.toString(), settingsName())) {
            log.warn("Failed to decode settings of type {}, using defaults: {}", type, exception.getMessage());
        }
    }

    private String settingsName() {
        String name = type.getRawClass().getSimpleName();
        return name.endsWith(SETTINGS_SUFFIX) && name.length() > SETTINGS_SUFFIX.length()
            ? name.substring(0, name.length() - SETTINGS_SUFFIX.length())
            : name;
    }

    public T decodeJson(String json) {
        try {
            return decode(DOCUMENT_MAPPER.readValue(json, DOCUMENT_TYPE));
        } catch (JacksonException exception) {
            log.warn("Failed to read settings of type {}, using defaults: {}", type, exception.getMessage());
            return defaults.get();
        }
    }

    public T decodeStrict(@Nullable Object data) {
        if (data == null) {
            throw new IllegalStateException("The stored " + type + " settings document is null");
        }
        return DOCUMENT_MAPPER.convertValue(completion.apply(data), type);
    }

    public Map<String, Object> encode(T value) {
        return toDocument(value);
    }
}
