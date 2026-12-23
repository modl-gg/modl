package gg.modl.backend.livemoderation.episode;

import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

@Component
public class PendingFlags {
    static final int MAX_TARGETS = 256;

    private final Map<String, Integer> byOutcome = new TreeMap<>();

    public synchronized void count(String outcomeTarget) {
        if (byOutcome.size() >= MAX_TARGETS && !byOutcome.containsKey(outcomeTarget)) {
            return;
        }
        byOutcome.merge(outcomeTarget, 1, Integer::sum);
    }

    public synchronized int of(String outcomeTarget) {
        return byOutcome.getOrDefault(outcomeTarget, 0);
    }

    public synchronized Map<String, Integer> snapshot() {
        return Map.copyOf(byOutcome);
    }

    public synchronized void clear() {
        byOutcome.clear();
    }
}
