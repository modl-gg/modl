package gg.modl.voice.recording;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class AudienceLog {
    static final int MAX_SAMPLES = 1_024;
    static final int MAX_LISTENERS = 64;

    private final ArrayDeque<AudienceSample> samples = new ArrayDeque<>();

    synchronized void add(long nowMs, UUID[] listeners, int count, long groupHash) {
        int kept = Math.max(0, Math.min(Math.min(count, listeners.length), MAX_LISTENERS));
        if (samples.size() == MAX_SAMPLES) samples.pollFirst();
        samples.addLast(new AudienceSample(nowMs, listeners, kept, groupHash));
    }

    synchronized void evict(long cutoffMs) {
        while (samples.size() > 1) {
            AudienceSample first = samples.peekFirst();
            if (first == null || first.atMs() >= cutoffMs) return;
            samples.pollFirst();
        }
        AudienceSample only = samples.peekFirst();
        if (only != null && only.atMs() < cutoffMs - AudienceIntervals.SAMPLE_VALIDITY_MS) samples.pollFirst();
    }

    synchronized List<AudienceSample> between(long fromMs, long toMs) {
        List<AudienceSample> selected = new ArrayList<>();
        AudienceSample before = null;
        for (AudienceSample sample : samples) {
            if (sample.atMs() < fromMs) {
                before = sample;
            } else if (sample.atMs() < toMs) {
                selected.add(sample);
            }
        }
        if (before != null) selected.add(0, before);
        return selected;
    }

    synchronized boolean anyHeardBy(UUID listener, long fromMs, long toMs) {
        for (AudienceSample sample : samples) {
            if (sample.atMs() + AudienceIntervals.SAMPLE_VALIDITY_MS > fromMs && sample.atMs() < toMs && sample.heardBy(listener)) return true;
        }
        return false;
    }
}
