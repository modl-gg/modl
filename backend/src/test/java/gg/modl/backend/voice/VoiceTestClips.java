package gg.modl.backend.voice;

import com.google.protobuf.UnknownFieldSet;
import gg.modl.proto.modl.v1.VoiceAudience;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.OggOpusTrackWriter;
import gg.modl.voice.format.OpusSilence;
import gg.modl.voice.format.ScannedVoiceClip;
import gg.modl.voice.format.VoiceClipArchiveWriter;
import gg.modl.voice.format.VoiceClipFormat;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceLimits;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

public final class VoiceTestClips {
    public static final String TARGET = "00000000-0000-4000-8000-000000000001";
    public static final String REPORTER = "00000000-0000-4000-8000-000000000002";
    public static final String BYSTANDER = "00000000-0000-4000-8000-000000000003";
    public static final String SECOND_BYSTANDER = "00000000-0000-4000-8000-000000000004";
    public static final Instant STARTED_AT = Instant.ofEpochMilli(1_750_000_000_000L);
    private static final int DURATION_MS = 2_000;
    private static final int FRAME_MS = 20;
    private static final int PACKETS = 25;
    private static final int UNKNOWN_FIELD = 900;

    private VoiceTestClips() {
    }

    public static byte[] twoSpeakers() {
        return archive(manifest(TARGET)
            .addTracks(track(0, TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 200))
            .addTracks(track(1, REPORTER, VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, 1_000))
            .build(), List.of(opus(200), opus(1_000)));
    }

    public static byte[] threeSpeakers() {
        return archive(manifest(TARGET)
            .addTracks(track(0, TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 200))
            .addTracks(track(1, REPORTER, VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, 1_000))
            .addTracks(track(2, BYSTANDER, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 600))
            .addAudience(VoiceAudience.newBuilder().setAtMs(1_000).setSpeakerIndex(1).setListenerTracks(0b101))
            .addAudience(VoiceAudience.newBuilder().setAtMs(600).setSpeakerIndex(2).setListenerTracks(0b011).setOutsideListeners(2))
            .build(), List.of(opus(200), opus(1_000), opus(600)));
    }

    public static byte[] twoBystanders() {
        return archive(manifest(TARGET)
            .addTracks(track(0, TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 200))
            .addTracks(track(1, REPORTER, VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, 1_000))
            .addTracks(track(2, BYSTANDER, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 600))
            .addTracks(track(3, SECOND_BYSTANDER, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 800))
            .build(), List.of(opus(200), opus(1_000), opus(600), opus(800)));
    }

    public static byte[] staffWithReporterTrack() {
        return archive(manifest(TARGET).setReason(VoiceCaptureReason.VOICE_CAPTURE_REASON_STAFF)
            .addTracks(track(0, TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 200))
            .addTracks(track(1, REPORTER, VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, 1_000))
            .build(), List.of(opus(200), opus(1_000)));
    }

    public static byte[] staffTargetOnly() {
        return archive(manifest(TARGET).setReason(VoiceCaptureReason.VOICE_CAPTURE_REASON_STAFF)
            .addTracks(track(0, TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 200))
            .build(), List.of(opus(200)));
    }

    public static byte[] staffWithBystander() {
        return archive(manifest(TARGET).setReason(VoiceCaptureReason.VOICE_CAPTURE_REASON_STAFF)
            .addTracks(track(0, TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 200))
            .addTracks(track(1, BYSTANDER, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 600))
            .build(), List.of(opus(200), opus(600)));
    }

    public static byte[] bystandersAsReporters() {
        return archive(manifest(TARGET)
            .addTracks(track(0, TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 200))
            .addTracks(track(1, REPORTER, VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, 1_000))
            .addTracks(track(2, BYSTANDER, VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, 600))
            .addTracks(track(3, SECOND_BYSTANDER, VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, 800))
            .build(), List.of(opus(200), opus(1_000), opus(600), opus(800)));
    }

    public static byte[] bystanderInMonoAndStereo() {
        return archive(manifest(TARGET)
            .addTracks(track(0, TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 200))
            .addTracks(track(1, REPORTER, VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, 1_000))
            .addTracks(track(2, BYSTANDER, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 600))
            .addTracks(track(3, BYSTANDER, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 800).setChannels(2))
            .build(), List.of(opus(200), opus(1_000), opus(600), opus(800, 2)));
    }

    public static byte[] targetInMonoAndStereo() {
        return archive(manifest(TARGET)
            .addTracks(track(0, TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 200))
            .addTracks(track(1, REPORTER, VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, 1_000))
            .addTracks(track(2, TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 800).setChannels(2))
            .build(), List.of(opus(200), opus(1_000), opus(800, 2)));
    }

    public static byte[] quietAndLoudBystanders() {
        return archive(manifest(TARGET)
            .addTracks(track(0, TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 200))
            .addTracks(track(1, REPORTER, VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, 1_000))
            .addTracks(track(2, BYSTANDER, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 600).setSpeechMs(100))
            .addTracks(track(3, SECOND_BYSTANDER, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 800))
            .addAudience(VoiceAudience.newBuilder().setAtMs(900).setSpeakerIndex(3).setListenerTracks(0b1111))
            .build(), List.of(opus(200), opus(1_000), opus(600), opus(800)));
    }

    public static byte[] withUnknownField(byte[] source) {
        try {
            ScannedVoiceClip scanned = VoiceClipScan.scan(source);
            VoiceClipManifest manifest = scanned.manifest().toBuilder()
                .setUnknownFields(UnknownFieldSet.newBuilder()
                    .addField(UNKNOWN_FIELD, UnknownFieldSet.Field.newBuilder().addVarint(7).build())
                    .build())
                .build();
            List<byte[]> tracks = IntStream.range(0, manifest.getTracksCount())
                .mapToObj(scanned::track)
                .map(entry -> Arrays.copyOfRange(source, entry.dataOffset(), entry.dataOffset() + entry.size()))
                .toList();
            return archive(manifest, tracks);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static byte[] ofTarget(String targetUuid) {
        return archive(manifest(targetUuid)
            .addTracks(track(0, targetUuid, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 200))
            .build(), List.of(opus(200)));
    }

    private static VoiceClipManifest.Builder manifest(String targetUuid) {
        return VoiceClipManifest.newBuilder()
            .setFormatVersion(VoiceClipFormat.FORMAT_VERSION)
            .setClipStartedAtMs(STARTED_AT.toEpochMilli())
            .setDurationMs(DURATION_MS)
            .setServerName("survival")
            .setMcVersion("1.21.11")
            .setTargetUuid(targetUuid)
            .setReason(VoiceCaptureReason.VOICE_CAPTURE_REASON_REPORT)
            .setVoicePlugin(VoicePlugin.newBuilder().setKind(VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT).setVersion("2.6.27"))
            .setSampleRate(VoiceClipFormat.SAMPLE_RATE);
    }

    private static VoiceTrack.Builder track(int index, String uuid, VoiceTrackRole role, int startMs) {
        int lastPacketMs = startMs + (PACKETS - 1) * FRAME_MS;
        return VoiceTrack.newBuilder().setIndex(index).setSpeakerUuid(uuid).setSpeakerName("Speaker" + index).setRole(role)
            .setChannels(1).setPacketCount(PACKETS).setSpeechMs(PACKETS * FRAME_MS).setFirstPacketMs(startMs)
            .setLastPacketMs(lastPacketMs).addSpans(VoiceSpan.newBuilder().setStartMs(startMs).setEndMs(lastPacketMs + FRAME_MS));
    }

    private static byte[] opus(int startMs) {
        return opus(startMs, 1);
    }

    private static byte[] opus(int startMs, int channels) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            OggOpusTrackWriter writer = new OggOpusTrackWriter(out, 1, channels, DURATION_MS, VoiceLimits.MAX_SVC_PACKET_BYTES);
            byte[] packet = OpusSilence.packet(channels, 1);
            for (int i = 0; i < PACKETS; i++) {
                writer.packet(startMs + (long) i * FRAME_MS, packet, 0, packet.length);
            }
            writer.finish();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] archive(VoiceClipManifest manifest, List<byte[]> tracks) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            VoiceClipArchiveWriter.write(out, manifest, tracks);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
