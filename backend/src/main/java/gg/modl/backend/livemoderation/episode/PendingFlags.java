package gg.modl.backend.livemoderation.episode;

import gg.modl.backend.livemoderation.HourlyCounts;
import java.time.Clock;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class PendingFlags {
    static final int MAX_TARGETS = 256;
    static final int HOURS = 24;

    private final HourlyCounts<String> byOutcome;

    public PendingFlags(Clock clock) {
        this.byOutcome = new HourlyCounts<>(clock, HOURS);
    }

    public synchronized void count(String outcomeTarget) {
        if (byOutcome.total(outcomeTarget) > 0 || byOutcome.totals().size() < MAX_TARGETS) {
            byOutcome.add(outcomeTarget, 1);
        }
    }

    public synchronized int of(String outcomeTarget) {
        return Math.toIntExact(byOutcome.total(outcomeTarget));
    }

    public synchronized Map<String, Integer> snapshot() {
        return byOutcome.totals().entrySet().stream()
            .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, total -> Math.toIntExact(total.getValue())));
    }
}
