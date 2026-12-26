package gg.modl.backend.migration.service;

import gg.modl.backend.migration.validation.MigrationValidator;
import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class ImportedValues {
    private final MigrationValidator validator;

    ImportedValues(MigrationValidator validator) {
        this.validator = validator;
    }

    @Nullable
    String text(@Nullable Object value, int maxCodePoints) {
        return value instanceof String text ? validator.sanitizeString(text, maxCodePoints) : null;
    }

    @Nullable
    String label(@Nullable Object value, int maxCodePoints) {
        String text = text(value, maxCodePoints);
        return text == null || text.isEmpty() ? null : text;
    }

    @Nullable
    static Long wholeNumber(@Nullable Object value) {
        if (value instanceof Long || value instanceof Integer) {
            return ((Number) value).longValue();
        }
        return value instanceof Number number ? (long) number.doubleValue() : null;
    }

    static List<?> items(@Nullable Object value) {
        return value instanceof List<?> items ? items : List.of();
    }

    static List<Map<?, ?>> objects(@Nullable Object value) {
        List<Map<?, ?>> objects = new ArrayList<>();
        for (Object item : items(value)) {
            if (item instanceof Map<?, ?> object) {
                objects.add(object);
            }
        }
        return objects;
    }
}
