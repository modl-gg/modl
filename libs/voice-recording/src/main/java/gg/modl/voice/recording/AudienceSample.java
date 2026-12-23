package gg.modl.voice.recording;

import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;

final class AudienceSample {
    static final long OVERHEAD_BYTES = 64L;
    static final long BYTES_PER_LISTENER = 16L;
    private static final Comparator<UUID> LISTENER_ORDER = (a, b) ->
            compare(a.getMostSignificantBits(), a.getLeastSignificantBits(), b.getMostSignificantBits(), b.getLeastSignificantBits());

    private final long atMs;
    private final long[] listeners;
    private final int listenerCount;
    private final long groupHash;

    AudienceSample(long atMs, UUID[] listeners, int stored, int listenerCount, long groupHash) {
        this.atMs = atMs;
        this.listeners = sortedDistinct(listeners, stored);
        this.listenerCount = Math.max(listenerCount, storedListeners());
        this.groupHash = groupHash;
    }

    long atMs() {
        return atMs;
    }

    int listenerCount() {
        return listenerCount;
    }

    long bytes() {
        return OVERHEAD_BYTES + BYTES_PER_LISTENER * storedListeners();
    }

    boolean heardBy(UUID listener) {
        long most = listener.getMostSignificantBits();
        long least = listener.getLeastSignificantBits();
        int low = 0;
        int high = storedListeners() - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int order = compare(listeners[2 * middle], listeners[2 * middle + 1], most, least);
            if (order == 0) return true;
            if (order < 0) low = middle + 1;
            else high = middle - 1;
        }
        return false;
    }

    long groupHash() {
        return groupHash;
    }

    boolean grouped() {
        return groupHash != VoiceRecorder.NO_GROUP;
    }

    private int storedListeners() {
        return listeners.length / 2;
    }

    private static long[] sortedDistinct(UUID[] listeners, int count) {
        UUID[] sorted = Arrays.copyOf(listeners, count);
        Arrays.sort(sorted, LISTENER_ORDER);
        long[] pairs = new long[2 * count];
        int kept = 0;
        for (UUID listener : sorted) {
            long most = listener.getMostSignificantBits();
            long least = listener.getLeastSignificantBits();
            if (kept > 0 && compare(pairs[2 * kept - 2], pairs[2 * kept - 1], most, least) == 0) continue;
            pairs[2 * kept] = most;
            pairs[2 * kept + 1] = least;
            kept++;
        }
        if (kept == count) return pairs;
        long[] distinct = new long[2 * kept];
        System.arraycopy(pairs, 0, distinct, 0, distinct.length);
        return distinct;
    }

    private static int compare(long mostA, long leastA, long mostB, long leastB) {
        int byMost = Long.compare(mostA, mostB);
        return byMost != 0 ? byMost : Long.compare(leastA, leastB);
    }
}
