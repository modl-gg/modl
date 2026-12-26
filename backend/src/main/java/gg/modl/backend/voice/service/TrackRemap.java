package gg.modl.backend.voice.service;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public record TrackRemap(Map<Integer, Integer> kept, Set<Integer> removed) {
    static final int REMOVED = -1;

    public TrackRemap {
        kept = Collections.unmodifiableMap(new TreeMap<>(kept));
        removed = Collections.unmodifiableSet(new TreeSet<>(removed));
    }

    static TrackRemap ofKept(int[] kept) {
        Map<Integer, Integer> moved = new TreeMap<>();
        Set<Integer> removed = new TreeSet<>();
        for (int index = 0; index < kept.length; index++) {
            if (kept[index] == REMOVED) {
                removed.add(index);
            } else {
                moved.put(index, kept[index]);
            }
        }
        return new TrackRemap(moved, removed);
    }

    public boolean identity() {
        return removed.isEmpty() && kept.entrySet().stream().allMatch(entry -> entry.getKey().equals(entry.getValue()));
    }
}
