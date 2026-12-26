package gg.modl.backend.livemoderation;

import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

public final class HourlyCounts<K> {
    private static final long HOUR_SECONDS = Duration.ofHours(1).toSeconds();

    private final Clock clock;
    private final int hours;
    private final NavigableMap<Long, Map<K, Long>> byHour = new TreeMap<>();

    public HourlyCounts(Clock clock, int hours) {
        this.clock = clock;
        this.hours = hours;
    }

    public void add(K key, long amount) {
        kept().computeIfAbsent(currentHour(), ignored -> new HashMap<>()).merge(key, amount, Long::sum);
    }

    public long at(long hour, K key) {
        return kept().getOrDefault(hour, Map.of()).getOrDefault(key, 0L);
    }

    public long total(K key) {
        return kept().values().stream().mapToLong(counts -> counts.getOrDefault(key, 0L)).sum();
    }

    public Map<K, Long> totals() {
        Map<K, Long> totals = new HashMap<>();
        kept().values().forEach(counts -> counts.forEach((key, count) -> totals.merge(key, count, Long::sum)));
        return totals;
    }

    public int measuredHours() {
        NavigableMap<Long, Map<K, Long>> kept = kept();
        return kept.isEmpty() ? 0 : (int) (currentHour() - kept.firstKey() + 1);
    }

    public long currentHour() {
        return Math.floorDiv(clock.instant().getEpochSecond(), HOUR_SECONDS);
    }

    public double elapsedShareOfHour() {
        return (double) Math.floorMod(clock.instant().getEpochSecond(), HOUR_SECONDS) / HOUR_SECONDS;
    }

    private NavigableMap<Long, Map<K, Long>> kept() {
        long current = currentHour();
        byHour.headMap(current - hours, true).clear();
        byHour.tailMap(current, false).clear();
        return byHour;
    }
}
