package gg.modl.voice.recording;

import gg.modl.evidence.budget.EvidenceShare;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class AudienceLog {
    static final int MAX_SAMPLES = 1_024;
    static final int MAX_STORED_LISTENERS = 512;

    private final EvidenceShare share;
    private final ArrayDeque<AudienceSample> samples = new ArrayDeque<>();
    private long chargedBytes;

    AudienceLog(EvidenceShare share) {
        this.share = share;
    }

    synchronized void add(long nowMs, UUID[] listeners, int count, long groupHash) {
        if (samples.size() == MAX_SAMPLES) drop(samples.pollFirst());
        keep(new AudienceSample(nowMs, listeners, stored(listeners, count), present(listeners, count), groupHash));
    }

    synchronized void latestOnly(long nowMs, UUID[] listeners, int count, long groupHash) {
        clear();
        keep(new AudienceSample(nowMs, listeners, stored(listeners, count), present(listeners, count), groupHash));
    }

    synchronized void evict(long cutoffMs) {
        while (samples.size() > 1) {
            AudienceSample first = samples.peekFirst();
            if (first == null || first.atMs() >= cutoffMs) return;
            drop(samples.pollFirst());
        }
        AudienceSample only = samples.peekFirst();
        if (only != null && only.atMs() < cutoffMs - AudienceIntervals.SAMPLE_VALIDITY_MS) drop(samples.pollFirst());
    }

    synchronized void clear() {
        samples.clear();
        share.free(chargedBytes);
        chargedBytes = 0;
    }

    synchronized long chargedBytes() {
        return chargedBytes;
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

    private void keep(AudienceSample sample) {
        samples.addLast(sample);
        chargedBytes += sample.bytes();
        share.charge(sample.bytes());
    }

    private void drop(@Nullable AudienceSample sample) {
        if (sample == null) return;
        chargedBytes -= sample.bytes();
        share.free(sample.bytes());
    }

    private static int present(UUID[] listeners, int count) {
        return Math.max(0, Math.min(count, listeners.length));
    }

    private static int stored(UUID[] listeners, int count) {
        return Math.min(present(listeners, count), MAX_STORED_LISTENERS);
    }
}
