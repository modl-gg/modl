package gg.modl.backend.ai.capability;

import java.time.Instant;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public record UsageLedgerDocument(Map<String, Pool> pools) {
    public static final UsageLedgerDocument EMPTY = new UsageLedgerDocument(Map.of());

    public UsageLedgerDocument {
        pools = pools == null ? Map.of() : Map.copyOf(pools);
    }

    public Pool pool(String name) {
        return pools.getOrDefault(name, Pool.EMPTY);
    }

    public long used(String pool, UsageMetric metric, UsageWindow window, Instant now) {
        return pool(pool).used(metric, window, now);
    }

    Optional<UsageRefusal> refusal(String pool, UsageUnit unit, List<UsageCeiling> ceilings, Instant now) {
        Pool counters = pool(pool);
        for (UsageCeiling ceiling : ceilings) {
            long charge = unit.amounts().getOrDefault(ceiling.metric(), 0L);
            if (charge == 0) {
                continue;
            }
            long used = counters.used(ceiling.metric(), ceiling.window(), now);
            if (used >= ceiling.limit() || used + charge > ceiling.limit()) {
                return Optional.of(new UsageRefusal(ceiling, ceiling.window().endOf(ceiling.window().bucketOf(now))));
            }
        }
        return Optional.empty();
    }

    UsageLedgerDocument charged(String pool, UsageUnit unit, Instant now) {
        return withPool(pool, pool(pool).adjusted(unit, now, 1));
    }

    UsageLedgerDocument refunded(String pool, UsageUnit unit, Instant chargedAt) {
        return withPool(pool, pool(pool).adjusted(unit, chargedAt, -1));
    }

    private UsageLedgerDocument withPool(String name, Pool counters) {
        Map<String, Pool> next = new LinkedHashMap<>(pools);
        next.put(name, counters);
        return new UsageLedgerDocument(next);
    }

    public record Pool(Map<UsageMetric, Counter> metrics) {
        public static final Pool EMPTY = new Pool(Map.of());

        public Pool {
            metrics = metrics == null ? Map.of() : Map.copyOf(metrics);
        }

        public long used(UsageMetric metric, UsageWindow window, Instant now) {
            Counter counter = metrics.get(metric);
            return counter == null ? 0 : counter.used(window, now);
        }

        Pool adjusted(UsageUnit unit, Instant at, int sign) {
            Map<UsageMetric, Counter> next = new EnumMap<>(UsageMetric.class);
            next.putAll(metrics);
            unit.amounts().forEach((metric, amount) -> next.put(metric,
                next.getOrDefault(metric, Counter.EMPTY).adjusted(at, sign * amount)));
            return new Pool(next);
        }
    }

    public record Counter(long hour, long hourAmount, long day, long dayAmount) {
        public static final Counter EMPTY = new Counter(0, 0, 0, 0);

        public long used(UsageWindow window, Instant now) {
            return switch (window) {
                case HOUR -> UsageWindow.HOUR.bucketOf(now) == hour ? hourAmount : 0;
                case DAY -> UsageWindow.DAY.bucketOf(now) == day ? dayAmount : 0;
            };
        }

        Counter adjusted(Instant at, long delta) {
            long atHour = UsageWindow.HOUR.bucketOf(at);
            long atDay = UsageWindow.DAY.bucketOf(at);
            long nextHourAmount = adjust(hour, hourAmount, atHour, delta);
            long nextDayAmount = adjust(day, dayAmount, atDay, delta);
            return new Counter(delta >= 0 ? Math.max(hour, atHour) : hour, nextHourAmount,
                delta >= 0 ? Math.max(day, atDay) : day, nextDayAmount);
        }

        private static long adjust(long bucket, long amount, long atBucket, long delta) {
            if (delta >= 0) {
                return atBucket == bucket ? amount + delta : atBucket > bucket ? delta : amount;
            }
            return atBucket == bucket ? Math.max(0, amount + delta) : amount;
        }
    }
}
