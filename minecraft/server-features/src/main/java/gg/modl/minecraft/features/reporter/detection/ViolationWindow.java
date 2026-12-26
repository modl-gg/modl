package gg.modl.minecraft.features.reporter.detection;

import java.util.concurrent.TimeUnit;

final class ViolationWindow {
    static final int MINUTES = 10;

    private final long[] minuteOfBucket = new long[MINUTES];
    private final int[] violations = new int[MINUTES];

    void add(long timestamp) {
        long minute = minuteOf(timestamp);
        int bucket = (int) (minute % MINUTES);
        if (minuteOfBucket[bucket] != minute) {
            minuteOfBucket[bucket] = minute;
            violations[bucket] = 0;
        }
        violations[bucket]++;
    }

    int count(long now) {
        long oldest = minuteOf(now) - MINUTES + 1;
        int total = 0;
        for (int bucket = 0; bucket < MINUTES; bucket++) {
            if (minuteOfBucket[bucket] >= oldest) total += violations[bucket];
        }
        return total;
    }

    private static long minuteOf(long timestamp) {
        return TimeUnit.MILLISECONDS.toMinutes(timestamp);
    }
}
