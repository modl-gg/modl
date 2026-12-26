package gg.modl.voice.format;

import io.github.jaredmdobson.concentus.OpusDecoder;
import io.github.jaredmdobson.concentus.OpusException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OggOpusTest {
    @Test
    void theOggChecksumIsTheUnreflectedCrcOfTheOggSpecification() {
        byte[] check = "123456789".getBytes(StandardCharsets.US_ASCII);
        assertEquals(0x89A1897F, OggCrc.update(0, check, 0, check.length));
    }

    @Test
    void frameDurationsFollowTheTableOfRfc6716() {
        int[] expected = {480, 960, 1920, 2880, 480, 960, 1920, 2880, 480, 960, 1920, 2880, 480, 960, 480, 960,
            120, 240, 480, 960, 120, 240, 480, 960, 120, 240, 480, 960, 120, 240, 480, 960};
        for (int config = 0; config < 32; config++) assertEquals(expected[config], OpusPacket.frameSamples(config << 3), "config " + config);
    }

    @Test
    void packetDurationsCountEveryFrameCode() throws VoiceFormatException {
        assertEquals(960, OpusPacket.samples(new byte[] {(byte) 0xF8, 1, 2}, 0, 3));
        assertEquals(1920, OpusPacket.samples(new byte[] {(byte) 0xF9, 1, 2}, 0, 3));
        assertEquals(1920, OpusPacket.samples(new byte[] {(byte) 0xFA, 1, 9, 8}, 0, 4));
        assertEquals(5 * 960, OpusPacket.samples(new byte[] {(byte) 0xFB, 5, 0, 0, 0, 0, 0}, 0, 7));
        assertEquals(3 * 960, OpusPacket.samples(new byte[] {(byte) 0xFB, (byte) 0x83, 1, 1, 7, 7, 7}, 0, 7));
        assertEquals(2 * 960, OpusPacket.samples(new byte[] {(byte) 0xFB, (byte) 0x42, 2, 5, 5, 9, 9}, 0, 7));
    }

    @Test
    void invalidPacketsAreRefused() {
        byte[][] invalid = {
            {},
            {(byte) 0xF9, 1, 2, 3},
            {(byte) 0xFA, 9, 1},
            {(byte) 0xFB, 0},
            {(byte) 0xFB, 7},
            {(byte) 0x1B, 3},
            {(byte) 0xFB, (byte) 0x42, (byte) 255},
            {(byte) 0xFB, (byte) 0x82, (byte) 200, 1},
        };
        for (byte[] packet : invalid) {
            VoiceFormatException refused = assertThrows(VoiceFormatException.class, () -> OpusPacket.samples(packet, 0, packet.length));
            assertEquals(VoiceRefusal.INVALID_OPUS_PACKET, refused.refusal());
        }
        byte[] tooLong = new byte[1277];
        tooLong[0] = (byte) 0xF8;
        assertThrows(VoiceFormatException.class, () -> OpusPacket.samples(tooLong, 0, tooLong.length));
    }

    @Test
    void theSilencePacketIsTheCeltSilenceFrameAndDecodesToZeros() throws OpusException, VoiceFormatException {
        assertEquals(List.of((byte) 0xF8, (byte) 0xFF, (byte) 0xFE), bytes(OpusSilence.packet20ms()));
        for (int channels = 1; channels <= 2; channels++) {
            for (int frames = 1; frames <= OpusSilence.MAX_FRAMES_PER_PACKET; frames++) {
                byte[] packet = OpusSilence.packet(channels, frames);
                assertEquals(frames * OpusSilence.FRAME_SAMPLES, OpusPacket.samples(packet, 0, packet.length));
                OpusDecoder decoder = new OpusDecoder(VoiceClipFormat.SAMPLE_RATE, channels);
                short[] pcm = new short[OpusPacket.MAX_PACKET_SAMPLES * channels];
                int decoded = decoder.decode(packet, 0, packet.length, pcm, 0, OpusPacket.MAX_PACKET_SAMPLES, false);
                assertEquals(frames * OpusSilence.FRAME_SAMPLES, decoded);
                for (int i = 0; i < decoded * channels; i++) assertEquals(0, pcm[i], "sample " + i);
            }
        }
    }

    @Test
    void aStreamRoundTripsThroughTheReaderWithOnePagePerSecond() throws IOException {
        List<byte[]> packets = TestClips.sine(250, 440, 1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        OggOpusStream stream = new OggOpusStream(out, 7, 1);
        for (byte[] packet : packets) stream.append(packet, 0, packet.length);
        stream.finish();
        byte[] ogg = out.toByteArray();

        OpusTrack track = OpusTrack.read(ogg, 0, ogg.length, VoiceLimits.MAX_SVC_PACKET_BYTES);

        assertEquals(250, track.packets().size());
        assertEquals(250L * TestClips.FRAME_SAMPLES, track.samples());
        for (int i = 0; i < packets.size(); i++) {
            assertEquals(bytes(packets.get(i)), bytes(track.packets().get(i).data()));
            assertEquals((long) i * TestClips.FRAME_SAMPLES, track.packets().get(i).startSample());
        }
        OpusTrackInfo info = OggOpusReader.read(ogg, 0, ogg.length, VoiceLimits.MAX_SVC_PACKET_BYTES, (start, data, offset, length) -> {
        });
        assertEquals(2 + 5, info.pages());
    }

    @Test
    void theTrackWriterFillsGapsWithSilenceAndKeepsTheGranuleOnTheClipClock() throws IOException {
        int duration = 10_000;
        List<byte[]> speech = TestClips.sine(50, 300, 1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        OggOpusTrackWriter writer = new OggOpusTrackWriter(out, 3, 1, duration, VoiceLimits.MAX_SVC_PACKET_BYTES);
        long[] arrivals = new long[speech.size()];
        for (int i = 0; i < 25; i++) arrivals[i] = 1_000 + i * 20L + (i % 3);
        for (int i = 25; i < 50; i++) arrivals[i] = 6_000 + (i - 25) * 20L;
        for (int i = 0; i < speech.size(); i++) assertTrue(writer.packet(arrivals[i], speech.get(i), 0, speech.get(i).length));
        OggOpusTrackWriter.TrackTiming timing = writer.finish();
        byte[] ogg = out.toByteArray();

        assertEquals(50, timing.packets());
        assertEquals(0, timing.droppedPackets());
        assertTrue(Math.abs(timing.durationMs() - duration) <= 20, "duration " + timing.durationMs());
        long decoded = TestClips.decodedSamples(ogg, 1);
        assertTrue(Math.abs(VoiceClipFormat.samplesToMs(decoded) - duration) <= 20, "decoded " + decoded);
        OpusTrack track = OpusTrack.read(ogg, 0, ogg.length, VoiceLimits.MAX_SVC_PACKET_BYTES);
        long firstSpeech = -1;
        long secondSpeech = -1;
        for (OpusTrack.TimedPacket packet : track.packets()) {
            if (bytes(packet.data()).equals(bytes(speech.get(0)))) firstSpeech = packet.startSample();
            if (bytes(packet.data()).equals(bytes(speech.get(25)))) secondSpeech = packet.startSample();
        }
        assertEquals(1_000L * VoiceClipFormat.SAMPLES_PER_MS, firstSpeech);
        assertEquals(6_000L * VoiceClipFormat.SAMPLES_PER_MS, secondSpeech);
        for (OpusTrack.TimedPacket packet : track.packets()) assertTrue(packet.samples() <= OpusPacket.MAX_PACKET_SAMPLES);
    }

    @Test
    void aBurstAfterAStallIsKeptWhereItWasSpoken() throws IOException {
        List<byte[]> speech = TestClips.sine(10, 300, 1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        OggOpusTrackWriter writer = new OggOpusTrackWriter(out, 3, 1, 2_000, VoiceLimits.MAX_SVC_PACKET_BYTES);
        for (byte[] packet : speech) assertTrue(writer.packet(200, packet, 0, packet.length));

        OggOpusTrackWriter.TrackTiming timing = writer.finish();

        assertEquals(10, timing.packets());
        assertEquals(0, timing.droppedPackets());
        assertEquals(2_000, timing.durationMs());
        OpusTrack track = OpusTrack.read(out.toByteArray(), 0, out.size(), VoiceLimits.MAX_SVC_PACKET_BYTES);
        OpusTrack.TimedPacket first = track.packets().get(1);
        assertEquals(bytes(speech.get(0)), bytes(first.data()));
        assertEquals(20L * VoiceClipFormat.SAMPLES_PER_MS, first.startSample());
    }

    @Test
    void everyBurstAfterItsOwnStallIsKept() throws IOException {
        List<byte[]> speech = TestClips.sine(20, 300, 1);
        OggOpusTrackWriter writer = new OggOpusTrackWriter(new ByteArrayOutputStream(), 3, 1, 2_000, VoiceLimits.MAX_SVC_PACKET_BYTES);
        for (int i = 0; i < speech.size(); i++) writer.packet(i < 10 ? 200 : 400, speech.get(i), 0, speech.get(i).length);

        OggOpusTrackWriter.TrackTiming timing = writer.finish();

        assertEquals(20, timing.packets());
        assertEquals(0, timing.droppedPackets());
        assertEquals(2_000, timing.durationMs());
    }

    @Test
    void aBurstLongerThanHalfASecondIsCutAndCounted() throws IOException {
        List<byte[]> speech = TestClips.sine(30, 300, 1);
        OggOpusTrackWriter writer = new OggOpusTrackWriter(new ByteArrayOutputStream(), 3, 1, 2_000, VoiceLimits.MAX_SVC_PACKET_BYTES);
        for (byte[] packet : speech) writer.packet(1_000, packet, 0, packet.length);

        OggOpusTrackWriter.TrackTiming timing = writer.finish();

        assertEquals(27, timing.packets());
        assertEquals(3, timing.droppedPackets());
    }

    @Test
    void aBurstAtTheEndOfAClipPassesTheScan() throws IOException {
        List<byte[]> speech = TestClips.sine(10, 300, 1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        OggOpusTrackWriter writer = new OggOpusTrackWriter(out, 3, 1, 2_000, VoiceLimits.MAX_SVC_PACKET_BYTES);
        for (byte[] packet : speech) writer.packet(1_990, packet, 0, packet.length);

        OggOpusTrackWriter.TrackTiming timing = writer.finish();

        assertEquals(10, timing.packets());
        assertEquals(2_000, timing.durationMs());
        VoiceClipScan.scan(TestClips.valid().withTrack(1, out.toByteArray()).archive());
    }

    @Test
    void invalidAndOversizedPacketsAreSkippedByTheTrackWriter() throws IOException {
        OggOpusTrackWriter writer = new OggOpusTrackWriter(new ByteArrayOutputStream(), 3, 1, 2_000, VoiceLimits.MAX_SVC_PACKET_BYTES);
        assertFalse(writer.packet(0, new byte[] {(byte) 0xFB, 0}, 0, 2));
        assertFalse(writer.packet(20, new byte[1_276], 0, 1_276));
        assertEquals(2, writer.finish().invalidPackets());
    }

    private static List<Byte> bytes(byte[] data) {
        Byte[] boxed = new Byte[data.length];
        for (int i = 0; i < data.length; i++) boxed[i] = data[i];
        return List.of(boxed);
    }
}
