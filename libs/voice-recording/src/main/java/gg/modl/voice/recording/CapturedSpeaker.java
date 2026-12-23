package gg.modl.voice.recording;

import gg.modl.voice.format.TimeSpan;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

final class CapturedSpeaker {
    private final UUID uuid;
    private final String name;
    private final @Nullable RingSnapshot snapshot;
    private final List<AudienceSample> audience;
    private final List<TimeSpan> mutedAttempts;
    private @Nullable List<TimeSpan> speech;
    private List<TimeSpan> whispered = Collections.emptyList();

    CapturedSpeaker(UUID uuid, String name, @Nullable RingSnapshot snapshot, List<AudienceSample> audience, List<TimeSpan> mutedAttempts) {
        this.uuid = uuid;
        this.name = name;
        this.snapshot = snapshot;
        this.audience = Collections.unmodifiableList(audience);
        this.mutedAttempts = Collections.unmodifiableList(mutedAttempts);
    }

    UUID uuid() {
        return uuid;
    }

    String name() {
        return name;
    }

    @Nullable RingSnapshot snapshot() {
        return snapshot;
    }

    List<AudienceSample> audience() {
        return audience;
    }

    List<TimeSpan> mutedAttempts() {
        return mutedAttempts;
    }

    List<TimeSpan> speech() {
        List<TimeSpan> computed = speech;
        if (computed != null) return computed;
        SpeechSpans spans = new SpeechSpans();
        RingSnapshot ring = snapshot;
        if (ring != null) ring.visit(spans);
        computed = Collections.unmodifiableList(spans.spans());
        whispered = Collections.unmodifiableList(spans.whispered());
        speech = computed;
        return computed;
    }

    boolean whisperedAt(long atMs) {
        speech();
        return Intervals.contains(whispered, atMs);
    }

    long groupHashAt(long atMs) {
        long group = VoiceRecorder.NO_GROUP;
        for (AudienceSample sample : audience) {
            if (sample.atMs() > atMs) break;
            group = sample.groupHash();
        }
        return group;
    }

    List<TimeSpan> heardBy(UUID listener, long fromMs, long toMs) {
        return AudienceIntervals.heardBy(audience, listener, fromMs, toMs);
    }

    void release() {
        RingSnapshot ring = snapshot;
        if (ring != null) ring.release();
    }
}
