package gg.modl.voice.format;

import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Message;
import gg.modl.proto.modl.v1.MutedAttempt;
import gg.modl.proto.modl.v1.VoiceAudience;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class GoldenArchiveTest {
    private static final String ARCHIVE = "golden-v1" + VoiceClipFormat.FILE_EXTENSION;
    private static final String LISTING = "golden-v1.txt";
    private static final int DURATION_MS = 3_000;

    @Test
    void theWriterReproducesTheGoldenArchiveAndItsListing() throws IOException {
        if (Boolean.getBoolean("modl.regenerateVoiceGolden")) regenerate();
        byte[] golden = resource(ARCHIVE);
        ScannedVoiceClip scanned = VoiceClipScan.scan(golden);

        List<byte[]> rewritten = new ArrayList<>();
        for (int i = 0; i < scanned.manifest().getTracksCount(); i++) {
            ArchiveEntry entry = scanned.track(i);
            byte[] stored = Arrays.copyOfRange(golden, entry.dataOffset(), entry.dataOffset() + entry.size());
            byte[] again = rewriteTrack(stored, scanned.manifest().getTracks(i).getChannels(), scanned.manifest().getDurationMs());
            assertArrayEquals(stored, again, "track " + i);
            rewritten.add(again);
        }
        assertArrayEquals(golden, TestClips.archive(scanned.manifest(), rewritten));
        assertEquals(new String(resource(LISTING), StandardCharsets.UTF_8), listing(golden));
    }

    private static void regenerate() throws IOException {
        byte[] archive = goldenArchive();
        Path sources = Paths.get(System.getProperty("modl.voiceGoldenSources"));
        Files.write(sources.resolve(ARCHIVE), archive);
        Files.write(sources.resolve(LISTING), listing(archive).getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] goldenArchive() throws IOException {
        byte[] target = TestClips.track(DURATION_MS, 400, TestClips.sine(40, 440, 1), 1);
        ByteArrayOutputStream context = new ByteArrayOutputStream();
        OggOpusTrackWriter writer = new OggOpusTrackWriter(context, 2, 2, DURATION_MS, VoiceLimits.MAX_SVC_PACKET_BYTES);
        List<byte[]> stereo = TestClips.sine(30, 550, 2);
        for (int i = 0; i < stereo.size(); i++) writer.packet(1_600 + i * 20L, stereo.get(i), 0, stereo.get(i).length);
        writer.finish();
        VoiceClipManifest manifest = TestClips.manifest(DURATION_MS)
                .addTracks(TestClips.trackEntry(0, TestClips.TARGET, "Target", VoiceTrackRole.VOICE_TRACK_ROLE_TARGET)
                        .setPacketCount(40).setSpeechMs(800).setFirstPacketMs(400).setLastPacketMs(1_180)
                        .addSpans(VoiceSpan.newBuilder().setStartMs(400).setEndMs(1_200).setGroupIdHash(0x1234_5678_9ABC_DEF0L)))
                .addTracks(VoiceTrack.newBuilder(TestClips.trackEntry(1, TestClips.OTHER, "+Bedrock_Friend", VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT).build())
                        .setChannels(2).setPacketCount(30).setSpeechMs(600).setFirstPacketMs(1_600).setLastPacketMs(2_180)
                        .addSpans(VoiceSpan.newBuilder().setStartMs(1_600).setEndMs(2_200).setWhisper(true)))
                .addAudience(VoiceAudience.newBuilder().setAtMs(400).setSpeakerIndex(0).setListenerTracks(0b10).setOutsideListeners(3))
                .addAudience(VoiceAudience.newBuilder().setAtMs(1_600).setSpeakerIndex(1).setListenerTracks(0b01))
                .addMutedAttempts(MutedAttempt.newBuilder().setSpeakerIndex(1).setStartMs(2_400).setDurationMs(300))
                .build();
        List<byte[]> tracks = new ArrayList<>();
        tracks.add(target);
        tracks.add(context.toByteArray());
        return TestClips.archive(manifest, tracks);
    }

    private static byte[] rewriteTrack(byte[] stored, int channels, long durationMs) throws IOException {
        OpusTrack track = OpusTrack.read(stored, 0, stored.length, VoiceLimits.MAX_SVC_PACKET_BYTES);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int serial = (int) LittleEndian.u32(stored, 14);
        OggOpusTrackWriter writer = new OggOpusTrackWriter(out, serial, channels, durationMs, VoiceLimits.MAX_SVC_PACKET_BYTES);
        for (OpusTrack.TimedPacket packet : track.packets()) {
            if (silent(packet.data(), channels)) continue;
            writer.packet(VoiceClipFormat.samplesToMs(packet.startSample()), packet.data(), 0, packet.data().length);
        }
        writer.finish();
        return out.toByteArray();
    }

    private static boolean silent(byte[] packet, int channels) {
        for (int frames = 1; frames <= OpusSilence.MAX_FRAMES_PER_PACKET; frames++) {
            if (Arrays.equals(OpusSilence.packet(channels, frames), packet)) return true;
        }
        return false;
    }

    private static String listing(byte[] archive) throws IOException {
        ScannedVoiceClip scanned = VoiceClipScan.scan(archive);
        StringBuilder out = new StringBuilder();
        out.append("modl-voice-golden ").append(VoiceClipFormat.FORMAT_VERSION).append('\n');
        out.append("archive ").append(ARCHIVE).append(" bytes ").append(archive.length).append(" sha256 ").append(sha256(archive)).append('\n');
        for (ArchiveEntry entry : scanned.entries()) {
            out.append("entry ").append(entry.name()).append(" header ").append(entry.headerOffset()).append(" data ").append(entry.dataOffset())
                    .append(" size ").append(entry.size()).append(" crc32 ").append(String.format(Locale.ROOT, "%08x", entry.crc())).append('\n');
        }
        for (int i = 0; i < scanned.tracks().size(); i++) {
            OpusTrackInfo info = scanned.tracks().get(i);
            String name = VoiceClipFormat.trackEntry(i);
            out.append("track ").append(name).append(" channels ").append(info.channels()).append(" samples ").append(info.samples())
                    .append(" packets ").append(info.packets()).append(" pages ").append(info.pages()).append('\n');
            ArchiveEntry entry = scanned.track(i);
            int position = entry.dataOffset();
            for (int page = 0; page < info.pages(); page++) {
                int segments = archive[position + 26] & 0xFF;
                int length = OggOpusStream.HEADER_BYTES + segments;
                for (int s = 0; s < segments; s++) length += archive[position + OggOpusStream.HEADER_BYTES + s] & 0xFF;
                out.append("page ").append(name).append(' ').append(page).append(" flags ").append(archive[position + 5] & 0xFF)
                        .append(" granule ").append(LittleEndian.s64(archive, position + 6)).append(" segments ").append(segments)
                        .append(" bytes ").append(length).append('\n');
                position += length;
            }
        }
        flatten(out, "manifest", scanned.manifest());
        return out.toString();
    }

    private static void flatten(StringBuilder out, String path, Message message) {
        for (Map.Entry<FieldDescriptor, Object> field : message.getAllFields().entrySet()) {
            FieldDescriptor descriptor = field.getKey();
            String fieldPath = path + "." + descriptor.getName();
            if (descriptor.isRepeated()) {
                List<?> values = (List<?>) field.getValue();
                for (int i = 0; i < values.size(); i++) value(out, fieldPath + "[" + i + "]", values.get(i));
            } else {
                value(out, fieldPath, field.getValue());
            }
        }
    }

    private static void value(StringBuilder out, String path, Object value) {
        if (value instanceof Message message) {
            flatten(out, path, message);
        } else {
            out.append(path).append(' ').append(value).append('\n');
        }
    }

    private static String sha256(byte[] data) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(data)) hex.append(String.format(Locale.ROOT, "%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] resource(String name) throws IOException {
        if (Boolean.getBoolean("modl.regenerateVoiceGolden")) return Files.readAllBytes(Paths.get(System.getProperty("modl.voiceGoldenSources"), name));
        try (InputStream in = GoldenArchiveTest.class.getResourceAsStream(name)) {
            assertNotNull(in, name + " is missing: run the test with -Pmodl.regenerateVoiceGolden=true");
            return in.readAllBytes();
        }
    }
}
