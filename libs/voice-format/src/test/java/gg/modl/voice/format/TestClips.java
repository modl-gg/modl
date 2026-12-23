package gg.modl.voice.format;

import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import io.github.jaredmdobson.concentus.OpusApplication;
import io.github.jaredmdobson.concentus.OpusDecoder;
import io.github.jaredmdobson.concentus.OpusEncoder;
import io.github.jaredmdobson.concentus.OpusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class TestClips {
    static final String TARGET = "00000000-0000-4000-8000-000000000001";
    static final String OTHER = "00000000-0000-4000-8000-000000000002";
    static final int FRAME_MS = 20;
    static final int FRAME_SAMPLES = 960;

    private TestClips() {
    }

    static List<byte[]> sine(int frames, double frequency, int channels) {
        try {
            OpusEncoder encoder = new OpusEncoder(VoiceClipFormat.SAMPLE_RATE, channels, OpusApplication.OPUS_APPLICATION_VOIP);
            encoder.setBitrate(24_000);
            encoder.setComplexity(5);
            List<byte[]> packets = new ArrayList<>(frames);
            short[] pcm = new short[FRAME_SAMPLES * channels];
            byte[] out = new byte[1275];
            for (int frame = 0; frame < frames; frame++) {
                for (int i = 0; i < FRAME_SAMPLES; i++) {
                    long sample = (long) frame * FRAME_SAMPLES + i;
                    short value = (short) Math.round(Math.sin(2 * Math.PI * frequency * sample / VoiceClipFormat.SAMPLE_RATE) * 8000);
                    for (int channel = 0; channel < channels; channel++) pcm[i * channels + channel] = value;
                }
                int length = encoder.encode(pcm, 0, FRAME_SAMPLES, out, 0, out.length);
                byte[] packet = new byte[length];
                System.arraycopy(out, 0, packet, 0, length);
                packets.add(packet);
            }
            return packets;
        } catch (OpusException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] track(int durationMs, long startMs, List<byte[]> packets, int channels) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        OggOpusTrackWriter writer = new OggOpusTrackWriter(out, 1, channels, durationMs, VoiceLimits.MAX_SVC_PACKET_BYTES);
        for (int i = 0; i < packets.size(); i++) writer.packet(startMs + (long) i * FRAME_MS, packets.get(i), 0, packets.get(i).length);
        writer.finish();
        return out.toByteArray();
    }

    static VoiceTrack.Builder trackEntry(int index, String uuid, String name, VoiceTrackRole role) {
        return VoiceTrack.newBuilder().setIndex(index).setSpeakerUuid(uuid).setSpeakerName(name).setRole(role).setChannels(1);
    }

    static VoiceClipManifest.Builder manifest(int durationMs) {
        return VoiceClipManifest.newBuilder()
                .setFormatVersion(VoiceClipFormat.FORMAT_VERSION)
                .setClipStartedAtMs(1_750_000_000_000L)
                .setDurationMs(durationMs)
                .setServerName("survival")
                .setMcVersion("1.21.11")
                .setTargetUuid(TARGET)
                .setReason(VoiceCaptureReason.VOICE_CAPTURE_REASON_REPORT)
                .setVoicePlugin(VoicePlugin.newBuilder().setKind(VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT).setVersion("2.6.27"))
                .setSampleRate(VoiceClipFormat.SAMPLE_RATE);
    }

    static Clip valid() throws IOException {
        int duration = 2_000;
        byte[] target = track(duration, 200, sine(25, 440, 1), 1);
        byte[] other = track(duration, 1_000, sine(20, 660, 1), 1);
        VoiceClipManifest manifest = manifest(duration)
                .addTracks(trackEntry(0, TARGET, "Target", VoiceTrackRole.VOICE_TRACK_ROLE_TARGET)
                        .setPacketCount(25).setSpeechMs(500).setFirstPacketMs(200).setLastPacketMs(680)
                        .addSpans(VoiceSpan.newBuilder().setStartMs(200).setEndMs(700)))
                .addTracks(trackEntry(1, OTHER, "Reporter", VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER)
                        .setPacketCount(20).setSpeechMs(400).setFirstPacketMs(1_000).setLastPacketMs(1_380)
                        .addSpans(VoiceSpan.newBuilder().setStartMs(1_000).setEndMs(1_400)))
                .build();
        List<byte[]> tracks = new ArrayList<>();
        tracks.add(target);
        tracks.add(other);
        return new Clip(manifest, tracks);
    }

    static byte[] archive(VoiceClipManifest manifest, List<byte[]> tracks) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        VoiceClipArchiveWriter.write(out, manifest, tracks);
        return out.toByteArray();
    }

    static long decodedSamples(byte[] ogg, int channels) throws IOException {
        OpusTrack track = OpusTrack.read(ogg, 0, ogg.length, VoiceLimits.MAX_PLASMO_PACKET_BYTES);
        try {
            OpusDecoder decoder = new OpusDecoder(VoiceClipFormat.SAMPLE_RATE, channels);
            short[] pcm = new short[OpusPacket.MAX_PACKET_SAMPLES * channels];
            long samples = 0;
            for (OpusTrack.TimedPacket packet : track.packets()) {
                samples += decoder.decode(packet.data(), 0, packet.data().length, pcm, 0, OpusPacket.MAX_PACKET_SAMPLES, false);
            }
            return samples;
        } catch (OpusException e) {
            throw new IllegalStateException(e);
        }
    }

    static final class Clip {
        final VoiceClipManifest manifest;
        final List<byte[]> tracks;

        Clip(VoiceClipManifest manifest, List<byte[]> tracks) {
            this.manifest = manifest;
            this.tracks = Collections.unmodifiableList(tracks);
        }

        byte[] archive() throws IOException {
            return TestClips.archive(manifest, tracks);
        }

        Clip withManifest(VoiceClipManifest replaced) {
            return new Clip(replaced, new ArrayList<>(tracks));
        }

        Clip withTrack(int index, byte[] replaced) {
            List<byte[]> changed = new ArrayList<>(tracks);
            changed.set(index, replaced);
            return new Clip(manifest, changed);
        }
    }
}
