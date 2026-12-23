package gg.modl.voice.recording;

import gg.modl.proto.modl.v1.MutedAttempt;
import gg.modl.proto.modl.v1.VoiceAudience;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.SpeakerIds;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipFormat;
import gg.modl.voice.format.VoiceClipLayout;
import gg.modl.voice.format.VoiceLimits;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

final class ClipComposer {
    private final Logger logger;

    ClipComposer(Logger logger) {
        this.logger = logger;
    }

    PlanOutcome plan(CaptureSpec spec, ViewSelection selection, @Nullable PacketDecryptor decryptor) throws IOException {
        long fromMs = spec.fromMs();
        long toMs = spec.getUntilMs();
        int durationMs = (int) (toMs - fromMs);
        int maxPacketBytes = VoiceClipFormat.maxPacketBytes(spec.getVoicePlugin().getKind());
        ClipPlan.Builder plan = new ClipPlan.Builder(fromMs, toMs, durationMs, maxPacketBytes, decryptor, logger);
        List<ClipPlan.PlannedTrack> tracks = new ArrayList<>();
        int serial = 1;
        for (SelectedTrack selected : selection.tracks()) {
            boolean target = selected.role() == VoiceTrackRole.VOICE_TRACK_ROLE_TARGET;
            if (!target && !SpeakerIds.name(selected.speaker().name())) continue;
            List<ClipPlan.PlannedTrack> measured = plan.measure(selected, serial);
            if (target && readableSpeechMs(measured) == 0) return PlanOutcome.refused(VoiceCapture.Refusal.UNREADABLE);
            tracks.addAll(measured);
            serial += ClipPlan.SERIALS_PER_SPEAKER;
        }
        while (true) {
            if (tracks.size() <= VoiceLimits.MAX_TRACKS) {
                VoiceClipManifest manifest = manifest(spec, fromMs, durationMs, tracks);
                VoiceClipLayout layout = ClipPlan.layout(manifest, tracks);
                if (layout.size() <= VoiceLimits.MAX_COMPRESSED_BYTES) return PlanOutcome.planned(plan.build(manifest, layout, tracks));
            }
            if (!dropQuietestContext(tracks)) return PlanOutcome.refused(VoiceCapture.Refusal.TOO_LARGE);
        }
    }

    private static long readableSpeechMs(List<ClipPlan.PlannedTrack> tracks) {
        long total = 0;
        for (ClipPlan.PlannedTrack track : tracks) total += track.track().speechMs();
        return total;
    }

    private static boolean dropQuietestContext(List<ClipPlan.PlannedTrack> tracks) {
        Map<UUID, Long> speech = new LinkedHashMap<>();
        for (ClipPlan.PlannedTrack track : tracks) {
            if (track.selected().role() != VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT) continue;
            speech.merge(track.selected().speaker().uuid(), track.track().speechMs(), Long::sum);
        }
        @Nullable UUID quietest = null;
        long least = Long.MAX_VALUE;
        for (Map.Entry<UUID, Long> entry : speech.entrySet()) {
            if (entry.getValue() < least) {
                least = entry.getValue();
                quietest = entry.getKey();
            }
        }
        if (quietest == null) return false;
        UUID dropped = quietest;
        tracks.removeIf(track -> track.selected().speaker().uuid().equals(dropped));
        return true;
    }

    private static VoiceClipManifest manifest(CaptureSpec spec, long fromMs, int durationMs, List<ClipPlan.PlannedTrack> tracks) {
        VoiceClipManifest.Builder manifest = VoiceClipManifest.newBuilder()
                .setFormatVersion(VoiceClipFormat.FORMAT_VERSION)
                .setClipStartedAtMs(fromMs)
                .setDurationMs(durationMs)
                .setServerName(spec.getServerName())
                .setMcVersion(spec.getMcVersion())
                .setTargetUuid(spec.getTarget().toString())
                .setReason(spec.getReason())
                .setVoicePlugin(spec.getVoicePlugin())
                .setSampleRate(VoiceClipFormat.SAMPLE_RATE);
        for (int index = 0; index < tracks.size(); index++) manifest.addTracks(trackEntry(tracks.get(index), index, fromMs));
        addAudience(manifest, tracks, fromMs, durationMs);
        addMutedAttempts(manifest, tracks, fromMs, durationMs);
        return manifest.build();
    }

    private static VoiceTrack trackEntry(ClipPlan.PlannedTrack planned, int index, long fromMs) {
        ComposedTrack track = planned.track();
        SelectedTrack selected = track.selected();
        VoiceTrack.Builder entry = VoiceTrack.newBuilder()
                .setIndex(index)
                .setSpeakerUuid(selected.speaker().uuid().toString())
                .setSpeakerName(selected.speaker().name())
                .setRole(selected.role())
                .setPacketCount(track.packets())
                .setSpeechMs((int) Math.min(Integer.MAX_VALUE, track.speechMs()))
                .setFirstPacketMs((int) Math.max(0, track.firstPacketMs() - fromMs))
                .setLastPacketMs((int) Math.max(0, track.lastPacketMs() - fromMs))
                .setChannels(track.channels());
        for (TimeSpan span : ManifestSpans.bounded(track.spans(), VoiceLimits.MAX_SPANS_PER_TRACK)) {
            VoiceSpan.Builder voiceSpan = VoiceSpan.newBuilder()
                    .setStartMs((int) (span.startMs() - fromMs))
                    .setEndMs((int) (span.endMs() - fromMs))
                    .setWhisper(selected.speaker().whisperedAt(span.startMs()));
            long group = selected.speaker().groupHashAt(span.startMs());
            if (group != VoiceRecorder.NO_GROUP) voiceSpan.setGroupIdHash(group);
            entry.addSpans(voiceSpan);
        }
        return entry.build();
    }

    private static void addAudience(VoiceClipManifest.Builder manifest, List<ClipPlan.PlannedTrack> tracks, long fromMs, int durationMs) {
        List<VoiceAudience> samples = new ArrayList<>();
        for (int index = 0; index < tracks.size(); index++) {
            ComposedTrack track = tracks.get(index).track();
            CapturedSpeaker speaker = track.selected().speaker();
            for (AudienceSample sample : speaker.audience()) {
                long at = sample.atMs();
                if (at < fromMs || at - fromMs > durationMs || !Intervals.containsInSorted(track.spans(), at)) continue;
                if (spokenOnEarlierTrack(tracks, index, speaker, at)) continue;
                int bits = 0;
                Set<UUID> inside = new HashSet<>();
                for (int other = 0; other < tracks.size(); other++) {
                    UUID listener = tracks.get(other).selected().speaker().uuid();
                    if (sample.heardBy(listener)) {
                        bits |= 1 << other;
                        inside.add(listener);
                    }
                }
                samples.add(VoiceAudience.newBuilder()
                        .setAtMs((int) (at - fromMs))
                        .setSpeakerIndex(index)
                        .setListenerTracks(bits)
                        .setOutsideListeners(Math.min(VoiceLimits.MAX_LISTENERS_PER_SAMPLE, sample.listenerCount() - inside.size()))
                        .build());
            }
        }
        samples.sort((a, b) -> a.getAtMs() != b.getAtMs() ? Integer.compare(a.getAtMs(), b.getAtMs()) : Integer.compare(a.getSpeakerIndex(), b.getSpeakerIndex()));
        manifest.addAllAudience(evenly(samples, VoiceLimits.MAX_AUDIENCE_SAMPLES));
    }

    private static boolean spokenOnEarlierTrack(List<ClipPlan.PlannedTrack> tracks, int index, CapturedSpeaker speaker, long atMs) {
        for (int earlier = 0; earlier < index; earlier++) {
            ComposedTrack track = tracks.get(earlier).track();
            if (track.selected().speaker() == speaker && Intervals.containsInSorted(track.spans(), atMs)) return true;
        }
        return false;
    }

    private static void addMutedAttempts(VoiceClipManifest.Builder manifest, List<ClipPlan.PlannedTrack> tracks, long fromMs, int durationMs) {
        if (tracks.isEmpty()) return;
        List<TimeSpan> attempts = tracks.get(0).selected().speaker().mutedAttempts();
        int first = Math.max(0, attempts.size() - VoiceLimits.MAX_MUTED_ATTEMPTS);
        for (TimeSpan attempt : attempts.subList(first, attempts.size())) {
            long start = Math.max(0, attempt.startMs() - fromMs);
            long end = Math.min(durationMs, attempt.endMs() - fromMs);
            if (end <= start) continue;
            manifest.addMutedAttempts(MutedAttempt.newBuilder().setSpeakerIndex(0).setStartMs((int) start).setDurationMs((int) (end - start)));
        }
    }

    private static <T> List<T> evenly(List<T> items, int limit) {
        if (items.size() <= limit) return items;
        List<T> kept = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) kept.add(items.get((int) ((long) i * items.size() / limit)));
        return kept;
    }
}
