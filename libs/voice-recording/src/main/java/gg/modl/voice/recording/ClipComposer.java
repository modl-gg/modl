package gg.modl.voice.recording;

import gg.modl.proto.modl.v1.MutedAttempt;
import gg.modl.proto.modl.v1.VoiceAudience;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.SpeakerIds;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipArchiveWriter;
import gg.modl.voice.format.VoiceClipFormat;
import gg.modl.voice.format.VoiceLimits;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

final class ClipComposer {
    private final Logger logger;

    ClipComposer(Logger logger) {
        this.logger = logger;
    }

    ComposedClip compose(CaptureSpec spec, ViewSelection selection, @Nullable PacketDecryptor decryptor) throws IOException {
        long fromMs = spec.fromMs();
        long toMs = spec.getUntilMs();
        int durationMs = (int) (toMs - fromMs);
        int maxPacketBytes = VoiceClipFormat.maxPacketBytes(spec.getVoicePlugin().getKind());
        List<ComposedTrack> tracks = new ArrayList<>();
        int serial = 1;
        for (SelectedTrack selected : selection.tracks()) {
            boolean target = selected.role() == VoiceTrackRole.VOICE_TRACK_ROLE_TARGET;
            if (!target && !SpeakerIds.name(selected.speaker().name())) continue;
            for (ComposedTrack track : TrackBuilder.build(selected, fromMs, toMs, durationMs, maxPacketBytes, serial, decryptor, logger)) {
                tracks.add(track);
                serial++;
            }
        }
        while (true) {
            VoiceClipManifest manifest = manifest(spec, fromMs, durationMs, tracks);
            List<byte[]> bytes = new ArrayList<>(tracks.size());
            for (ComposedTrack track : tracks) bytes.add(track.bytes());
            if (tracks.size() <= VoiceLimits.MAX_TRACKS && VoiceClipArchiveWriter.size(manifest, bytes) <= VoiceLimits.MAX_COMPRESSED_BYTES) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                VoiceClipArchiveWriter.write(out, manifest, bytes);
                return new ComposedClip(manifest, out.toByteArray());
            }
            if (!dropQuietestContext(tracks)) return ComposedClip.tooLarge();
        }
    }

    private static boolean dropQuietestContext(List<ComposedTrack> tracks) {
        @Nullable UUID quietest = null;
        long least = Long.MAX_VALUE;
        for (ComposedTrack track : tracks) {
            if (track.selected().role() != VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT) continue;
            long speech = track.selected().speechMs();
            if (speech < least) {
                least = speech;
                quietest = track.selected().speaker().uuid();
            }
        }
        if (quietest == null) return false;
        UUID dropped = quietest;
        tracks.removeIf(track -> track.selected().speaker().uuid().equals(dropped));
        return true;
    }

    private static VoiceClipManifest manifest(CaptureSpec spec, long fromMs, int durationMs, List<ComposedTrack> tracks) {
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

    private static VoiceTrack trackEntry(ComposedTrack track, int index, long fromMs) {
        SelectedTrack selected = track.selected();
        VoiceTrack.Builder entry = VoiceTrack.newBuilder()
                .setIndex(index)
                .setSpeakerUuid(selected.speaker().uuid().toString())
                .setSpeakerName(selected.speaker().name())
                .setRole(selected.role())
                .setPacketCount(track.packets())
                .setSpeechMs((int) Math.min(Integer.MAX_VALUE, selected.speechMs()))
                .setFirstPacketMs((int) Math.max(0, track.firstPacketMs() - fromMs))
                .setLastPacketMs((int) Math.max(0, track.lastPacketMs() - fromMs))
                .setChannels(track.channels());
        for (TimeSpan span : ManifestSpans.bounded(selected.included(), VoiceLimits.MAX_SPANS_PER_TRACK)) {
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

    private static void addAudience(VoiceClipManifest.Builder manifest, List<ComposedTrack> tracks, long fromMs, int durationMs) {
        List<VoiceAudience> samples = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (int index = 0; index < tracks.size(); index++) {
            SelectedTrack selected = tracks.get(index).selected();
            if (!seen.add(selected.speaker().uuid())) continue;
            for (AudienceSample sample : selected.speaker().audience()) {
                long at = sample.atMs();
                if (at < fromMs || at - fromMs > durationMs || !Intervals.contains(selected.included(), at)) continue;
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
                        .setOutsideListeners(Math.min(VoiceLimits.MAX_LISTENERS_PER_SAMPLE, sample.listeners().size() - inside.size()))
                        .build());
            }
        }
        samples.sort((a, b) -> a.getAtMs() != b.getAtMs() ? Integer.compare(a.getAtMs(), b.getAtMs()) : Integer.compare(a.getSpeakerIndex(), b.getSpeakerIndex()));
        manifest.addAllAudience(evenly(samples, VoiceLimits.MAX_AUDIENCE_SAMPLES));
    }

    private static void addMutedAttempts(VoiceClipManifest.Builder manifest, List<ComposedTrack> tracks, long fromMs, int durationMs) {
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
