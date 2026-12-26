package gg.modl.minecraft.features.staffmode;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
final class SidebarChanges {
    private final List<String> toRemove;
    private final Map<String, Integer> toSet;

    static SidebarChanges between(Map<String, Integer> shown, Map<String, Integer> next) {
        List<String> toRemove = new ArrayList<>();
        for (String entry : shown.keySet()) {
            if (!next.containsKey(entry)) toRemove.add(entry);
        }
        Map<String, Integer> toSet = new LinkedHashMap<>();
        next.forEach((entry, score) -> {
            if (!score.equals(shown.get(entry))) toSet.put(entry, score);
        });
        return new SidebarChanges(Collections.unmodifiableList(toRemove), Collections.unmodifiableMap(toSet));
    }
}
