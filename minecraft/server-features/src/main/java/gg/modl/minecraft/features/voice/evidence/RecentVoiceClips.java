package gg.modl.minecraft.features.voice.evidence;

import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.TimeSpan;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class RecentVoiceClips {
    static final long TOLERANCE_MS = 500L;
    static final int MAX_CLIPS_PER_TARGET = 4;
    static final int MAX_TARGETS = 512;

    private final Map<UUID, Deque<Remembered>> clips = new HashMap<>();

    synchronized @Nullable String covering(UUID target, List<TimeSpan> heard, long nowMs, long maxAgeMs) {
        if (heard.isEmpty()) return null;
        Deque<Remembered> remembered = clips.get(target);
        if (remembered == null) return null;
        prune(remembered, nowMs, maxAgeMs);
        if (remembered.isEmpty()) {
            clips.remove(target);
            return null;
        }
        for (Remembered clip : remembered) {
            if (clip.covers(heard)) return clip.clipId;
        }
        return null;
    }

    synchronized void remember(UUID target, String clipId, long capturedAtMs, VoiceClipManifest manifest) {
        List<TimeSpan> covered = targetSpans(manifest);
        if (covered.isEmpty()) return;
        if (!clips.containsKey(target) && clips.size() >= MAX_TARGETS) dropOldestTarget();
        Deque<Remembered> remembered = clips.computeIfAbsent(target, ignored -> new ArrayDeque<>());
        remembered.addFirst(new Remembered(clipId, capturedAtMs, covered));
        while (remembered.size() > MAX_CLIPS_PER_TARGET) remembered.removeLast();
    }

    synchronized void clear() {
        clips.clear();
    }

    static List<TimeSpan> targetSpans(VoiceClipManifest manifest) {
        long startedAt = manifest.getClipStartedAtMs();
        for (VoiceTrack track : manifest.getTracksList()) {
            if (track.getRole() != VoiceTrackRole.VOICE_TRACK_ROLE_TARGET) continue;
            List<TimeSpan> spans = new ArrayList<>(track.getSpansCount());
            for (VoiceSpan span : track.getSpansList()) {
                spans.add(new TimeSpan(startedAt + span.getStartMs(), startedAt + span.getEndMs()));
            }
            return Collections.unmodifiableList(spans);
        }
        return Collections.emptyList();
    }

    private static void prune(Deque<Remembered> remembered, long nowMs, long maxAgeMs) {
        Iterator<Remembered> clips = remembered.iterator();
        while (clips.hasNext()) {
            if (nowMs - clips.next().capturedAtMs > maxAgeMs) clips.remove();
        }
    }

    private void dropOldestTarget() {
        UUID oldest = null;
        long oldestAt = Long.MAX_VALUE;
        for (Map.Entry<UUID, Deque<Remembered>> entry : clips.entrySet()) {
            Remembered newest = entry.getValue().peekFirst();
            long at = newest == null ? Long.MIN_VALUE : newest.capturedAtMs;
            if (at < oldestAt) {
                oldestAt = at;
                oldest = entry.getKey();
            }
        }
        if (oldest != null) clips.remove(oldest);
    }

    private static final class Remembered {
        private final String clipId;
        private final long capturedAtMs;
        private final List<TimeSpan> covered;

        private Remembered(String clipId, long capturedAtMs, List<TimeSpan> covered) {
            this.clipId = clipId;
            this.capturedAtMs = capturedAtMs;
            this.covered = covered;
        }

        private boolean covers(List<TimeSpan> heard) {
            for (TimeSpan span : heard) {
                if (!coveredSpan(span)) return false;
            }
            return true;
        }

        private boolean coveredSpan(TimeSpan span) {
            for (TimeSpan clip : covered) {
                if (clip.startMs() - TOLERANCE_MS <= span.startMs() && span.endMs() <= clip.endMs() + TOLERANCE_MS) return true;
            }
            return false;
        }
    }
}
