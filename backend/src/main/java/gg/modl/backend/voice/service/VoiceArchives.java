package gg.modl.backend.voice.service;

import com.google.protobuf.UnknownFieldSet;
import gg.modl.backend.infrastructure.util.DigestUtils;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.proto.modl.v1.VoiceAudience;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.ArchiveEntry;
import gg.modl.voice.format.ScannedVoiceClip;
import gg.modl.voice.format.VoiceClipArchiveWriter;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceFormatException;
import gg.modl.voice.format.VoiceLimits;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

public final class VoiceArchives {
    private VoiceArchives() {
    }

    public static Optional<byte[]> readBounded(InputStream file, long size) throws IOException {
        if (size <= 0 || size > VoiceLimits.MAX_COMPRESSED_BYTES) {
            return Optional.empty();
        }
        byte[] data = file.readNBytes(Math.toIntExact(size) + 1);
        return data.length == size ? Optional.of(data) : Optional.empty();
    }

    public static String sha256(byte[] data) {
        return DigestUtils.sha256Hex(data);
    }

    public static ScannedVoiceClip scan(byte[] archive) throws VoiceFormatException {
        return VoiceClipScan.scan(archive);
    }

    public static List<VoiceClipSpeaker> speakersOf(VoiceClipManifest manifest) {
        List<VoiceClipSpeaker> speakers = new ArrayList<>(manifest.getTracksCount());
        for (int index = 0; index < manifest.getTracksCount(); index++) {
            VoiceTrack track = manifest.getTracks(index);
            speakers.add(new VoiceClipSpeaker(index, UuidUtils.normalize(track.getSpeakerUuid()), roleOf(track),
                Math.toIntExact(Math.min(Integer.MAX_VALUE, Integer.toUnsignedLong(track.getSpeechMs())))));
        }
        return speakers;
    }

    public static Optional<VoiceClipReason> reasonOf(VoiceCaptureReason reason) {
        return switch (reason) {
            case VOICE_CAPTURE_REASON_STAFF -> Optional.of(VoiceClipReason.STAFF);
            case VOICE_CAPTURE_REASON_LIVE_FLAG -> Optional.of(VoiceClipReason.LIVE_FLAG);
            case VOICE_CAPTURE_REASON_REPORT -> Optional.of(VoiceClipReason.REPORT);
            case VOICE_CAPTURE_REASON_UNSPECIFIED, UNRECOGNIZED -> Optional.empty();
        };
    }

    public static Optional<VoicePluginName> pluginOf(VoicePluginKind kind) {
        return switch (kind) {
            case VOICE_PLUGIN_KIND_PLASMO_VOICE -> Optional.of(VoicePluginName.PLASMO_VOICE);
            case VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT -> Optional.of(VoicePluginName.SIMPLE_VOICE_CHAT);
            case VOICE_PLUGIN_KIND_UNSPECIFIED, UNRECOGNIZED -> Optional.empty();
        };
    }

    public static RewrittenArchive ofTrack(VoiceClipManifest manifest, byte[] track) throws IOException {
        return write(manifest, List.of(track));
    }

    public static Optional<ReducedArchive> targetOnly(byte[] archive) throws IOException {
        ScannedVoiceClip scanned = VoiceClipScan.scan(archive);
        return keeping(archive, scanned, keptIndexes(scanned.manifest(), VoiceArchives::isTarget));
    }

    public static Optional<ReducedArchive> without(byte[] archive, String speakerUuid) throws IOException {
        return withoutAny(archive, Set.of(UuidUtils.normalize(speakerUuid)));
    }

    public static Optional<ReducedArchive> withoutAny(byte[] archive, Set<String> normalizedSpeakerUuids) throws IOException {
        ScannedVoiceClip scanned = VoiceClipScan.scan(archive);
        return keeping(archive, scanned, keptIndexes(scanned.manifest(), track -> isTarget(track)
            || !normalizedSpeakerUuids.contains(UuidUtils.normalize(track.getSpeakerUuid()))));
    }

    public static RewrittenArchive publicShare(byte[] archive) throws IOException {
        ScannedVoiceClip scanned = VoiceClipScan.scan(archive);
        VoiceClipManifest manifest = scanned.manifest();
        List<byte[]> tracks = new ArrayList<>();
        for (int index = 0; index < manifest.getTracksCount(); index++) {
            if (isTarget(manifest.getTracks(index))) {
                tracks.add(trackBytes(archive, scanned.track(index)));
            }
        }
        return write(publicShareManifest(manifest), tracks);
    }

    private static VoiceClipManifest publicShareManifest(VoiceClipManifest manifest) {
        VoiceClipManifest.Builder shared = VoiceClipManifest.newBuilder()
            .setFormatVersion(manifest.getFormatVersion())
            .setClipStartedAtMs(manifest.getClipStartedAtMs())
            .setDurationMs(manifest.getDurationMs())
            .setSampleRate(manifest.getSampleRate())
            .setTargetUuid(manifest.getTargetUuid())
            .setReason(manifest.getReason())
            .setVoicePlugin(VoicePlugin.newBuilder().setKind(manifest.getVoicePlugin().getKind()));
        manifest.getTracksList().stream()
            .filter(VoiceArchives::isTarget)
            .forEach(target -> shared.addTracks(publicShareTrack(target, shared.getTracksCount())));
        return shared.build();
    }

    private static VoiceTrack publicShareTrack(VoiceTrack target, int index) {
        VoiceTrack.Builder track = VoiceTrack.newBuilder()
            .setIndex(index)
            .setSpeakerUuid(target.getSpeakerUuid())
            .setSpeakerName(target.getSpeakerName())
            .setRole(target.getRole())
            .setChannels(target.getChannels())
            .setPacketCount(target.getPacketCount())
            .setSpeechMs(target.getSpeechMs())
            .setFirstPacketMs(target.getFirstPacketMs())
            .setLastPacketMs(target.getLastPacketMs());
        for (VoiceSpan span : target.getSpansList()) {
            track.addSpans(VoiceSpan.newBuilder().setStartMs(span.getStartMs()).setEndMs(span.getEndMs()));
        }
        return track.build();
    }

    private static boolean isTarget(VoiceTrack track) {
        return track.getRole() == VoiceTrackRole.VOICE_TRACK_ROLE_TARGET;
    }

    private static int[] keptIndexes(VoiceClipManifest manifest, Predicate<VoiceTrack> keeps) {
        int[] kept = new int[manifest.getTracksCount()];
        int next = 0;
        for (int index = 0; index < kept.length; index++) {
            kept[index] = keeps.test(manifest.getTracks(index)) ? next++ : TrackRemap.REMOVED;
        }
        return kept;
    }

    private static Optional<ReducedArchive> keeping(byte[] archive, ScannedVoiceClip scanned, int[] kept) throws IOException {
        TrackRemap remap = TrackRemap.ofKept(kept);
        if (remap.identity()) {
            return Optional.empty();
        }
        VoiceClipManifest manifest = scanned.manifest();
        VoiceClipManifest.Builder rewritten = manifest.toBuilder().clearTracks().clearAudience()
            .setUnknownFields(UnknownFieldSet.getDefaultInstance());
        List<byte[]> tracks = new ArrayList<>();
        for (int index = 0; index < kept.length; index++) {
            if (kept[index] != TrackRemap.REMOVED) {
                rewritten.addTracks(manifest.getTracks(index).toBuilder().setIndex(kept[index]));
                tracks.add(trackBytes(archive, scanned.track(index)));
            }
        }
        for (VoiceAudience sample : manifest.getAudienceList()) {
            int speaker = kept[sample.getSpeakerIndex()];
            if (speaker != TrackRemap.REMOVED) {
                rewritten.addAudience(sample.toBuilder().setSpeakerIndex(speaker).setListenerTracks(listeners(sample, kept)));
            }
        }
        return Optional.of(new ReducedArchive(write(rewritten.build(), tracks), remap));
    }

    private static int listeners(VoiceAudience sample, int[] kept) {
        int remapped = 0;
        for (int index = 0; index < kept.length; index++) {
            if (kept[index] != TrackRemap.REMOVED && (sample.getListenerTracks() & (1 << index)) != 0) {
                remapped |= 1 << kept[index];
            }
        }
        return remapped;
    }

    private static byte[] trackBytes(byte[] archive, ArchiveEntry entry) {
        return Arrays.copyOfRange(archive, entry.dataOffset(), entry.dataOffset() + entry.size());
    }

    private static RewrittenArchive write(VoiceClipManifest manifest, List<byte[]> tracks) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(tracks.stream().mapToInt(track -> track.length).sum() + 1024);
        VoiceClipArchiveWriter.write(out, manifest, tracks);
        byte[] rewritten = out.toByteArray();
        VoiceClipScan.scan(rewritten);
        return new RewrittenArchive(rewritten, manifest.getDurationMs(), speakersOf(manifest));
    }

    private static VoiceSpeakerRole roleOf(VoiceTrack track) {
        return switch (track.getRole()) {
            case VOICE_TRACK_ROLE_TARGET -> VoiceSpeakerRole.TARGET;
            case VOICE_TRACK_ROLE_REPORTER -> VoiceSpeakerRole.REPORTER;
            case VOICE_TRACK_ROLE_CONTEXT, VOICE_TRACK_ROLE_UNSPECIFIED, UNRECOGNIZED -> VoiceSpeakerRole.CONTEXT;
        };
    }

    public record ReducedArchive(RewrittenArchive archive, TrackRemap remap) {
    }

    public static final class RewrittenArchive {
        private final byte[] archive;
        private final int durationMs;
        private final List<VoiceClipSpeaker> speakers;

        RewrittenArchive(byte[] archive, int durationMs, List<VoiceClipSpeaker> speakers) {
            this.archive = archive;
            this.durationMs = durationMs;
            this.speakers = List.copyOf(speakers);
        }

        public byte[] archive() {
            return archive.clone();
        }

        public long size() {
            return archive.length;
        }

        public InputStream open() {
            return new ByteArrayInputStream(archive);
        }

        public int durationMs() {
            return durationMs;
        }

        public List<VoiceClipSpeaker> speakers() {
            return speakers;
        }

        public String sha256() {
            return VoiceArchives.sha256(archive);
        }
    }
}
