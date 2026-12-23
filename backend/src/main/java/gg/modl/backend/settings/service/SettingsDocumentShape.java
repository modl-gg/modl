package gg.modl.backend.settings.service;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.introspect.BeanPropertyDefinition;
import tools.jackson.databind.introspect.ClassIntrospector;

final class SettingsDocumentShape {
    private static final String JDK_PACKAGE_PREFIX = "java.";

    private final Map<String, SettingsDocumentShape> nestedDocuments;

    private SettingsDocumentShape(Map<String, SettingsDocumentShape> nestedDocuments) {
        this.nestedDocuments = nestedDocuments;
    }

    static SettingsDocumentShape of(JavaType type, SerializationConfig config) {
        return of(type, config, new HashSet<>());
    }

    private static SettingsDocumentShape of(JavaType type, SerializationConfig config, Set<JavaType> enclosing) {
        enclosing.add(type);
        ClassIntrospector introspector = config.classIntrospectorInstance().forOperation(config);
        Map<String, SettingsDocumentShape> nested = new LinkedHashMap<>();
        for (BeanPropertyDefinition property : introspector
            .introspectForSerialization(type, introspector.introspectClassAnnotations(type)).findProperties()) {
            JavaType propertyType = property.getPrimaryType();
            if (isDocument(propertyType) && !enclosing.contains(propertyType)) {
                nested.put(property.getName(), of(propertyType, config, enclosing));
            }
        }
        enclosing.remove(type);
        return new SettingsDocumentShape(Map.copyOf(nested));
    }

    private static boolean isDocument(JavaType type) {
        return type.isRecordType() || isBean(type);
    }

    private static boolean isBean(JavaType type) {
        return type.isConcrete()
            && !type.isContainerType()
            && !type.isEnumType()
            && !type.isPrimitive()
            && !type.getRawClass().getName().startsWith(JDK_PACKAGE_PREFIX);
    }

    Map<String, Object> storedOverDefaults(Map<String, Object> defaults, Map<?, ?> stored) {
        Map<String, Object> merged = new LinkedHashMap<>(defaults);
        stored.forEach((key, value) -> {
            String name = String.valueOf(key);
            merged.put(name, storedOverDefault(name, merged.get(name), value));
        });
        return merged;
    }

    private @Nullable Object storedOverDefault(String name, @Nullable Object defaultValue, @Nullable Object storedValue) {
        SettingsDocumentShape nested = nestedDocuments.get(name);
        if (nested != null && defaultValue instanceof Map<?, ?> defaultFields && storedValue instanceof Map<?, ?> storedFields) {
            return nested.storedOverDefaults(documentOf(defaultFields), storedFields);
        }
        return storedValue;
    }

    private static Map<String, Object> documentOf(Map<?, ?> fields) {
        Map<String, Object> document = new LinkedHashMap<>();
        fields.forEach((key, value) -> document.put(String.valueOf(key), value));
        return document;
    }
}
