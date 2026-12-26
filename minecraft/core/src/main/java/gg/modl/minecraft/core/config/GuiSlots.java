package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.util.YamlValues;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;

public final class GuiSlots {
    public static final int MAX = 14;

    private GuiSlots() {
    }

    static <T> Map<Integer, T> parse(Map<?, ?> section, Set<String> otherKeys, String menu,
                                     BiFunction<Integer, Map<String, Object>, @Nullable T> slot, Consumer<String> problems) {
        Map<Integer, T> slots = new HashMap<>();
        for (Map.Entry<?, ?> entry : section.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (otherKeys.contains(key)) continue;
            Integer slotNumber = YamlValues.coerceInt(key);
            if (slotNumber == null) {
                problems.accept("Skipping " + menu + " GUI entry '" + key + "': a slot is a number from 1 to " + MAX);
                continue;
            }
            if (slotNumber < 1 || slotNumber > MAX) {
                problems.accept("Skipping " + menu + " GUI slot " + slotNumber + ": the menu has the slots 1 to " + MAX);
                continue;
            }
            Map<String, Object> settings = settingsOf(entry.getValue(), menu + " GUI slot " + slotNumber, problems);
            T parsed = settings == null ? null : slot.apply(slotNumber, settings);
            if (parsed != null) slots.put(slotNumber, parsed);
        }
        return slots;
    }

    static @Nullable Map<String, Object> settingsOf(@Nullable Object value, String entry, Consumer<String> problems) {
        if (!(value instanceof Map)) {
            problems.accept("Skipping " + entry + ": expected a mapping but got "
                    + (value == null ? "null" : value.getClass().getSimpleName()));
            return null;
        }
        Map<String, Object> settings = new LinkedHashMap<>();
        for (Map.Entry<?, ?> setting : ((Map<?, ?>) value).entrySet()) {
            settings.put(String.valueOf(setting.getKey()), setting.getValue());
        }
        return settings;
    }
}
