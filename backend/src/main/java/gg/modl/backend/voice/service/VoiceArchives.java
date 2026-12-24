package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.util.DigestUtils;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.proto.modl.v1.MutedAttempt;
import gg.modl.proto.modl.v1.VoiceAudience;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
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

public final class VoiceArchives {
    private static final int NOT_KEPT = -1;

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

    public static RewrittenArchive targetOnly(byte[] archive) throws IOException {
        ScannedVoiceClip scanned = VoiceClipScan.scan(archive);
        return keeping(archive, scanned, keptIndexes(scanned.manifest(), index -> index == 0));
    }

    public static Optional<RewrittenArchive> without(byte[] archive, String speakerUuid) throws IOException {
        return withoutAny(archive, Set.of(UuidUtils.normalize(speakerUuid)));
    }

    public static Optional<RewrittenArchive> withoutAny(byte[] archive, Set<String> normalizedSpeakerUuids) throws IOException {
        ScannedVoiceClip scanned = VoiceClipScan.scan(archive);
        VoiceClipManifest manifest = scanned.manifest();
        int[] kept = keptIndexes(manifest, index -> index == 0
            || !normalizedSpeakerUuids.contains(UuidUtils.normalize(manifest.getTracks(index).getSpeakerUuid())));
        if (Arrays.stream(kept).allMatch(position -> position != NOT_KEPT)) {
            return Optional.empty();
        }
        return Optional.of(keeping(archive, scanned, kept));
    }

    public static RewrittenArchive publicShare(byte[] archive) throws IOException {
        ScannedVoiceClip scanned = VoiceClipScan.scan(archive);
        VoiceClipManifest manifest = publicShareManifest(scanned.manifest());
        return write(manifest, List.of(trackBytes(archive, scanned.track(0))));
    }

    static VoiceClipManifest publicShareManifest(VoiceClipManifest manifest) {
        VoiceTrack target = manifest.getTracks(0);
        VoiceTrack.Builder track = VoiceTrack.newBuilder()
            .setIndex(0)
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
        return VoiceClipManifest.newBuilder()
            .setFormatVersion(manifest.getFormatVersion())
            .setClipStartedAtMs(manifest.getClipStartedAtMs())
            .setDurationMs(manifest.getDurationMs())
            .setSampleRate(manifest.getSampleRate())
            .setTargetUuid(manifest.getTargetUuid())
            .setReason(manifest.getReason())
            .setVoicePlugin(VoicePlugin.newBuilder().setKind(manifest.getVoicePlugin().getKind()))
            .addTracks(track)
            .build();
    }

    private interface TrackFilter {
        boolean keeps(int index);
    }

    private static int[] keptIndexes(VoiceClipManifest manifest, TrackFilter filter) {
        int[] kept = new int[manifest.getTracksCount()];
        int next = 0;
        for (int index = 0; index < kept.length; index++) {
            kept[index] = filter.keeps(index) ? next++ : NOT_KEPT;
        }
        return kept;
    }

    private static RewrittenArchive keeping(byte[] archive, ScannedVoiceClip scanned, int[] kept) throws IOException {
        VoiceClipManifest manifest = scanned.manifest();
        VoiceClipManifest.Builder rewritten = manifest.toBuilder().clearTracks().clearAudience().clearMutedAttempts();
        List<byte[]> tracks = new ArrayList<>();
        for (int index = 0; index < kept.length; index++) {
            if (kept[index] != NOT_KEPT) {
                rewritten.addTracks(manifest.getTracks(index).toBuilder().setIndex(kept[index]));
                tracks.add(trackBytes(archive, scanned.track(index)));
            }
        }
        for (VoiceAudience sample : manifest.getAudienceList()) {
            int speaker = kept[sample.getSpeakerIndex()];
            if (speaker != NOT_KEPT) {
                rewritten.addAudience(sample.toBuilder().setSpeakerIndex(speaker).setListenerTracks(listeners(sample, kept)));
            }
        }
        for (MutedAttempt attempt : manifest.getMutedAttemptsList()) {
            int speaker = kept[attempt.getSpeakerIndex()];
            if (speaker != NOT_KEPT) {
                rewritten.addMutedAttempts(attempt.toBuilder().setSpeakerIndex(speaker));
            }
        }
        return write(rewritten.build(), tracks);
    }

    private static int listeners(VoiceAudience sample, int[] kept) {
        int remapped = 0;
        for (int index = 0; index < kept.length; index++) {
            if (kept[index] != NOT_KEPT && (sample.getListenerTracks() & (1 << index)) != 0) {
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
