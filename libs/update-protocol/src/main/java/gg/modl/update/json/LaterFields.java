package gg.modl.update.json;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class LaterFields {
    public static final LaterFields NONE = new LaterFields(Collections.<String, Object>emptyMap());

    private final Map<String, Object> values;

    private LaterFields(Map<String, Object> values) {
        this.values = values;
    }

    public static Set<String> known(String... names) {
        return Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(names)));
    }

    public static LaterFields of(JsonFields fields, Set<String> known) {
        Map<String, Object> rest = fields.except(known);
        return rest.isEmpty() ? NONE : new LaterFields(Collections.unmodifiableMap(rest));
    }

    public Map<String, Object> appendTo(Map<String, Object> json) {
        for (Map.Entry<String, Object> later : values.entrySet()) {
            if (!json.containsKey(later.getKey())) {
                json.put(later.getKey(), later.getValue());
            }
        }
        return json;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LaterFields && ((LaterFields) other).values.equals(values);
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }
}
