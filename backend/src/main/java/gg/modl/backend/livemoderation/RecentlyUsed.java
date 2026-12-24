package gg.modl.backend.livemoderation;

import java.util.LinkedHashMap;
import java.util.Map;

public final class RecentlyUsed {
    private RecentlyUsed() {
    }

    public static <K, V> Map<K, V> atMost(int capacity) {
        return new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > capacity;
            }
        };
    }
}
