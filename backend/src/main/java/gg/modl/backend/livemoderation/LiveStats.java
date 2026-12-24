package gg.modl.backend.livemoderation;

import java.time.Clock;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class LiveStats {
    static final int HOURS = 24 * 7;
    private static final long HOUR_SECONDS = Duration.ofHours(1).toSeconds();
    private static final long NO_HOUR = Long.MIN_VALUE;

    private final Clock clock;
    private final Bucket[] buckets = new Bucket[HOURS];

    public LiveStats(Clock clock) {
        this.clock = clock;
        for (int slot = 0; slot < HOURS; slot++) {
            buckets[slot] = new Bucket(NO_HOUR);
        }
    }

    public synchronized void add(Counter counter, long amount) {
        if (amount <= 0) {
            return;
        }
        long hour = currentHour();
        int slot = (int) Math.floorMod(hour, (long) HOURS);
        if (buckets[slot].hour != hour) {
            buckets[slot] = new Bucket(hour);
        }
        buckets[slot].counts.merge(counter, amount, Long::sum);
    }

    public synchronized long lastHour(Counter counter) {
        long second = clock.instant().getEpochSecond();
        long hour = Math.floorDiv(second, HOUR_SECONDS);
        double previousShare = 1.0 - (double) Math.floorMod(second, HOUR_SECONDS) / HOUR_SECONDS;
        return Math.round(countAt(hour, counter) + countAt(hour - 1, counter) * previousShare);
    }

    private long countAt(long hour, Counter counter) {
        Bucket bucket = buckets[(int) Math.floorMod(hour, (long) HOURS)];
        return bucket.hour == hour ? bucket.count(counter) : 0;
    }

    public synchronized Window measured(Counter counter) {
        long hour = currentHour();
        long total = 0;
        long earliest = hour;
        boolean measuredAny = false;
        for (Bucket bucket : buckets) {
            if (bucket.hour > hour - HOURS && bucket.hour <= hour && !bucket.counts.isEmpty()) {
                total += bucket.count(counter);
                earliest = Math.min(earliest, bucket.hour);
                measuredAny = true;
            }
        }
        return new Window(total, measuredAny ? (int) (hour - earliest + 1) : 0);
    }

    private long currentHour() {
        return Math.floorDiv(clock.instant().getEpochSecond(), HOUR_SECONDS);
    }

    private static final class Bucket {
        private final long hour;
        private final Map<Counter, Long> counts = new EnumMap<>(Counter.class);

        private Bucket(long hour) {
            this.hour = hour;
        }

        private long count(Counter counter) {
            return counts.getOrDefault(counter, 0L);
        }
    }

    public enum Counter {
        LINES,
        SCREENED_LINES,
        SCREENED_TOKENS,
        ESCALATIONS,
        ESCALATION_INPUT_TOKENS,
        ESCALATION_OUTPUT_TOKENS,
        DROPPED_LINES,
        FLAGS,
        VOICE_SPEECH_MS,
        VOICE_TRANSCRIBED_MS,
        VOICE_BILLED_SECONDS,
        DROPPED_SEGMENTS,
        DISRUPTIVE_MICROPHONES
    }

    public record Window(long total, int hours) {
        public long perDay() {
            return hours <= 0 ? 0 : total * 24 / hours;
        }
    }
}
