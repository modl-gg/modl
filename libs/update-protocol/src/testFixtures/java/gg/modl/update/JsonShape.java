package gg.modl.update;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class JsonShape {
    private static final String ELEMENT = "[]";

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

    static String requires(String file, Map<String, ?> sample, Reader reader) {
        if (!accepts(reader, sample)) {
            throw new IllegalStateException("The reader of " + file + " refuses its own sample");
        }
        List<String> required = new ArrayList<>();
        for (String path : fieldPaths("", sample)) {
            if (!accepts(reader, without(sample, Arrays.asList(path.split("\\."))))) {
                required.add(path);
            }
        }
        Collections.sort(required);
        StringBuilder line = new StringBuilder(file).append(" requires");
        for (String path : required) {
            line.append(' ').append(path);
        }
        return line.toString();
    }

    private static boolean accepts(Reader reader, Map<String, ?> json) {
        try {
            reader.read(Json.write(json));
            return true;
        } catch (Exception refused) {
            return false;
        }
    }

    private static List<String> fieldPaths(String prefix, Map<?, ?> object) {
        List<String> paths = new ArrayList<>();
        for (Map.Entry<?, ?> entry : object.entrySet()) {
            String path = prefix + entry.getKey();
            paths.add(path);
            Object value = entry.getValue();
            if (value instanceof Map) {
                paths.addAll(fieldPaths(path + ".", (Map<?, ?>) value));
            } else if (value instanceof List) {
                Set<String> elementPaths = new LinkedHashSet<>();
                for (Object element : (List<?>) value) {
                    if (element instanceof Map) {
                        elementPaths.addAll(fieldPaths(path + ELEMENT + ".", (Map<?, ?>) element));
                    }
                }
                paths.addAll(elementPaths);
            }
        }
        return paths;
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
