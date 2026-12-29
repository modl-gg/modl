package gg.modl.update;

import gg.modl.update.json.Json;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class JsonShape {
    private static final String ELEMENT = "[]";
    private static final String REQUIRES = "requires";
    private static final String ROOT = ".";

    interface Reader {
        void read(byte[] json) throws Exception;
    }

    private JsonShape() {
    }

    static Set<String> of(String file, Map<String, ?> object) {
        Set<String> lines = new LinkedHashSet<>();
        for (Map.Entry<String, ?> entry : object.entrySet()) {
            walk(file, entry.getKey(), entry.getValue(), lines);
        }
        return lines;
    }

    static List<String> requires(String file, Map<String, ?> sample, Reader reader) {
        if (!accepts(reader, sample)) {
            throw new IllegalStateException("The reader of " + file + " refuses its own sample");
        }
        Map<List<String>, Set<String>> objects = new LinkedHashMap<>();
        collectObjects(Collections.emptyList(), sample, objects);
        List<String> lines = new ArrayList<>();
        for (Map.Entry<List<String>, Set<String>> object : objects.entrySet()) {
            List<String> required = new ArrayList<>();
            for (String field : object.getValue()) {
                if (!accepts(reader, without(sample, append(object.getKey(), field)))) {
                    required.add(field);
                }
            }
            Collections.sort(required);
            StringBuilder line = new StringBuilder(REQUIRES).append(' ').append(file).append(' ').append(objectName(object.getKey()));
            for (String field : required) {
                line.append(' ').append(field);
            }
            lines.add(line.toString());
        }
        return lines;
    }

    private static boolean accepts(Reader reader, Map<String, ?> json) {
        try {
            reader.read(Json.write(json));
            return true;
        } catch (Exception refused) {
            return false;
        }
    }

    private static void collectObjects(List<String> path, Map<?, ?> object, Map<List<String>, Set<String>> objects) {
        Set<String> fields = objects.computeIfAbsent(path, ignored -> new LinkedHashSet<>());
        for (Map.Entry<?, ?> entry : object.entrySet()) {
            String field = String.valueOf(entry.getKey());
            fields.add(field);
            Object value = entry.getValue();
            if (value instanceof Map) {
                collectObjects(append(path, field), (Map<?, ?>) value, objects);
            } else if (value instanceof List) {
                for (Object element : (List<?>) value) {
                    if (element instanceof Map) {
                        collectObjects(append(path, field + ELEMENT), (Map<?, ?>) element, objects);
                    }
                }
            }
        }
    }

    private static List<String> append(List<String> path, String field) {
        List<String> longer = new ArrayList<>(path);
        longer.add(field);
        return Collections.unmodifiableList(longer);
    }

    private static String objectName(List<String> path) {
        return path.isEmpty() ? ROOT : String.join(".", path);
    }

    private static Map<String, Object> without(Map<?, ?> object, List<String> path) {
        Map<String, Object> copy = new LinkedHashMap<>();
        String head = path.get(0);
        for (Map.Entry<?, ?> entry : object.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (path.size() == 1 && key.equals(head)) {
                continue;
            }
            Object value = entry.getValue();
            if (path.size() > 1 && key.equals(head) && value instanceof Map) {
                copy.put(key, without((Map<?, ?>) value, path.subList(1, path.size())));
            } else if (path.size() > 1 && head.equals(key + ELEMENT) && value instanceof List) {
                List<Object> elements = new ArrayList<>();
                for (Object element : (List<?>) value) {
                    elements.add(element instanceof Map ? without((Map<?, ?>) element, path.subList(1, path.size())) : element);
                }
                copy.put(key, elements);
            } else {
                copy.put(key, value);
            }
        }
        return copy;
    }

    private static void walk(String file, String path, @Nullable Object value, Set<String> lines) {
        lines.add(file + " " + path + " " + typeOf(value));
        if (value instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                walk(file, path + "." + entry.getKey(), entry.getValue(), lines);
            }
        } else if (value instanceof List) {
            for (Object element : (List<?>) value) {
                walk(file, path + ELEMENT, element, lines);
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
