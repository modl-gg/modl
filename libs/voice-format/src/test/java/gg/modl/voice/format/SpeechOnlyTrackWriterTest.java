package gg.modl.voice.format;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpeechOnlyTrackWriterTest {
    @Test
    void onlySpeechSpansAreWrittenJoinedBy300MsOfSilenceAndTheTableMapsTimesBack() throws IOException {
        List<byte[]> first = TestClips.sine(50, 440, 1);
        List<byte[]> second = TestClips.sine(25, 660, 1);
        ByteArrayOutputStream clip = new ByteArrayOutputStream();
        OggOpusTrackWriter writer = new OggOpusTrackWriter(clip, 1, 1, 30_000, VoiceLimits.MAX_SVC_PACKET_BYTES);
        for (int i = 0; i < first.size(); i++) writer.packet(2_000 + i * 20L, first.get(i), 0, first.get(i).length);
        for (int i = 0; i < second.size(); i++) writer.packet(20_000 + i * 20L, second.get(i), 0, second.get(i).length);
        writer.finish();
        byte[] clipBytes = clip.toByteArray();
        OpusTrack track = OpusTrack.read(clipBytes, 0, clipBytes.length, VoiceLimits.MAX_SVC_PACKET_BYTES);
        List<TimeSpan> spans = Arrays.asList(new TimeSpan(20_000, 20_500), new TimeSpan(2_000, 3_000), new TimeSpan(2_500, 2_900));

        ByteArrayOutputStream request = new ByteArrayOutputStream();
        OffsetTable table = SpeechOnlyTrackWriter.write(request, 9, track, spans);
        byte[] requestBytes = request.toByteArray();
        OpusTrackInfo info = VoiceClipScan.scanSegment(requestBytes, 0, requestBytes.length, VoiceLimits.MAX_SVC_PACKET_BYTES);

        assertEquals(2, table.sections());
        assertEquals(1_500, table.speechMs());
        assertEquals(1_500 + SpeechOnlyTrackWriter.JOIN_MS, table.requestDurationMs());
        assertEquals(table.requestDurationMs(), info.durationMs());
        assertEquals(2_000, table.toClipMs(0));
        assertEquals(2_400, table.toClipMs(400));
        assertEquals(2_999, table.toClipMs(999));
        assertEquals(20_000, table.toClipMs(1_000 + SpeechOnlyTrackWriter.JOIN_MS));
        assertEquals(20_250, table.toClipMs(1_250 + SpeechOnlyTrackWriter.JOIN_MS));
        assertEquals(3_000, table.toClipMs(1_100));
        assertEquals(20_000, table.toClipMs(1_250));
        assertEquals(20_500, table.toClipMs(60_000));
        OpusTrack written = OpusTrack.read(requestBytes, 0, requestBytes.length, VoiceLimits.MAX_SVC_PACKET_BYTES);
        int speechPackets = 0;
        for (OpusTrack.TimedPacket packet : written.packets()) {
            long clipMs = table.toClipMs(VoiceClipFormat.samplesToMs(packet.startSample()));
            for (OpusTrack.TimedPacket original : track.packets()) {
                if (Arrays.equals(original.data(), packet.data()) && !silent(packet.data())) {
                    assertEquals(VoiceClipFormat.samplesToMs(original.startSample()), clipMs);
                    speechPackets++;
                }
            }
        }
        assertTrue(speechPackets >= 75, "speech packets " + speechPackets);
    }

    private static boolean silent(byte[] packet) {
        for (int frames = 1; frames <= OpusSilence.MAX_FRAMES_PER_PACKET; frames++) {
            if (Arrays.equals(OpusSilence.packet(1, frames), packet)) return true;
        }
        return false;
    }

    @Test
    void aTrackWithoutSpeechInTheSpansWritesAnEmptyRequest() throws IOException {
        ByteArrayOutputStream clip = new ByteArrayOutputStream();
        new OggOpusTrackWriter(clip, 1, 1, 1_000, VoiceLimits.MAX_SVC_PACKET_BYTES).finish();
        byte[] clipBytes = clip.toByteArray();
        OpusTrack track = OpusTrack.read(clipBytes, 0, clipBytes.length, VoiceLimits.MAX_SVC_PACKET_BYTES);

        OffsetTable table = SpeechOnlyTrackWriter.write(new ByteArrayOutputStream(), 1, track, Arrays.asList(new TimeSpan(5_000, 6_000)));

        assertEquals(0, table.sections());
        assertEquals(0, table.requestDurationMs());
        assertEquals(0, table.toClipMs(10));
    }
}
