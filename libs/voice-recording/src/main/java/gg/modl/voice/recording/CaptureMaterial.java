package gg.modl.voice.recording;

import gg.modl.voice.format.TimeSpan;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

final class CaptureMaterial {
    private final CapturedSpeaker target;
    private final List<CapturedSpeaker> others;

    private CaptureMaterial(CapturedSpeaker target, List<CapturedSpeaker> others) {
        this.target = target;
        this.others = others;
    }

    static CaptureMaterial collect(Speaker target, List<Speaker> candidates, long fromMs, long toMs) {
        CapturedSpeaker capturedTarget = captured(target, fromMs, toMs, target.muted().between(fromMs, toMs));
        List<CapturedSpeaker> others = new ArrayList<>(candidates.size());
        for (Speaker candidate : candidates) others.add(captured(candidate, fromMs, toMs, Collections.<TimeSpan>emptyList()));
        return new CaptureMaterial(capturedTarget, others);
    }

    ViewSelection select(CaptureSpec spec) {
        long fromMs = spec.fromMs();
        long toMs = spec.getUntilMs();
        switch (spec.getView()) {
            case REPORTER:
                UUID reporterId = spec.getReporter();
                if (reporterId == null) return ViewSelection.refused(VoiceCapture.Refusal.NOT_HEARD);
                CapturedSpeaker reporter = find(reporterId);
                List<CapturedSpeaker> rest = new ArrayList<>(others);
                if (reporter != null) rest.remove(reporter);
                CapturedSpeaker listener = reporter != null ? reporter
                        : new CapturedSpeaker(reporterId, "", null, Collections.<AudienceSample>emptyList(), Collections.<TimeSpan>emptyList());
                return ReporterView.select(target, listener, rest, fromMs, toMs, spec.getMaxContextSpeakers());
            case CONVERSATION:
                return ConversationView.select(target, others, fromMs, toMs, spec.getMaxContextSpeakers());
            case TARGET_ONLY:
            default:
                return ConversationView.targetOnly(target, fromMs, toMs);
        }
    }

    long recordBytes() {
        long total = 0;
        RingSnapshot snapshot = target.snapshot();
        if (snapshot != null) total += snapshot.recordBytes();
        for (CapturedSpeaker other : others) {
            RingSnapshot ring = other.snapshot();
            if (ring != null) total += ring.recordBytes();
        }
        return total;
    }

    void release() {
        target.release();
        for (CapturedSpeaker other : others) other.release();
    }

    private @Nullable CapturedSpeaker find(UUID uuid) {
        for (CapturedSpeaker other : others) {
            if (other.uuid().equals(uuid)) return other;
        }
        return null;
    }

    private static CapturedSpeaker captured(Speaker speaker, long fromMs, long toMs, List<TimeSpan> muted) {
        SpeakerRing ring = speaker.ring();
        RingSnapshot snapshot = ring == null ? null : ring.snapshot(fromMs, toMs);
        return new CapturedSpeaker(speaker.uuid(), speaker.name(), snapshot,
                speaker.audience().between(fromMs - AudienceIntervals.SAMPLE_VALIDITY_MS, toMs), muted);
    }
}
