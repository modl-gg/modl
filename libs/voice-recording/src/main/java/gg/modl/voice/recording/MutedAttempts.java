package gg.modl.voice.recording;

import gg.modl.voice.format.TimeSpan;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

final class MutedAttempts {
    static final int MAX_ATTEMPTS = 64;
    static final long MERGE_GAP_MS = 1_000L;
    static final long PACKET_MS = 20L;

    private final ArrayDeque<TimeSpan> attempts = new ArrayDeque<>();
    private long currentStart = -1;
    private long currentEnd = -1;

    synchronized void record(long nowMs) {
        if (currentStart >= 0 && nowMs - currentEnd <= MERGE_GAP_MS) {
            currentEnd = Math.max(currentEnd, nowMs + PACKET_MS);
            return;
        }
        close();
        currentStart = nowMs;
        currentEnd = nowMs + PACKET_MS;
    }

    synchronized void evict(long cutoffMs) {
        while (!attempts.isEmpty() && attempts.peekFirst().endMs() < cutoffMs) attempts.pollFirst();
        if (currentStart >= 0 && currentEnd < cutoffMs) {
            currentStart = -1;
            currentEnd = -1;
        }
    }

    synchronized List<TimeSpan> between(long fromMs, long toMs) {
        List<TimeSpan> selected = new ArrayList<>();
        for (TimeSpan attempt : attempts) {
            if (attempt.overlaps(fromMs, toMs)) selected.add(attempt.clip(fromMs, toMs));
        }
        if (currentStart >= 0) {
            TimeSpan current = new TimeSpan(currentStart, currentEnd);
            if (current.overlaps(fromMs, toMs)) selected.add(current.clip(fromMs, toMs));
        }
        return selected;
    }

    private void close() {
        if (currentStart < 0) return;
        if (attempts.size() == MAX_ATTEMPTS) attempts.pollFirst();
        attempts.addLast(new TimeSpan(currentStart, currentEnd));
        currentStart = -1;
        currentEnd = -1;
    }
}
