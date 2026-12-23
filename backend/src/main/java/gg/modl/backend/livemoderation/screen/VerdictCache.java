package gg.modl.backend.livemoderation.screen;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class VerdictCache {
    static final int CAPACITY = 10_000;
    static final Duration TIME_TO_LIVE = Duration.ofHours(24);

    private final Map<String, Cached> entries = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Cached> eldest) {
            return size() > CAPACITY;
        }
    };

    public synchronized Optional<ScreenScores> find(String key, Instant now) {
        Cached cached = entries.get(key);
        if (cached == null) {
            return Optional.empty();
        }
        if (cached.storedAt().plus(TIME_TO_LIVE).isBefore(now)) {
            entries.remove(key);
            return Optional.empty();
        }
        return Optional.of(cached.scores());
    }

    public synchronized void put(String key, ScreenScores scores, Instant now) {
        entries.put(key, new Cached(scores, now));
    }

    public synchronized void clear() {
        entries.clear();
    }

    private record Cached(ScreenScores scores, Instant storedAt) {
    }
}
