package gg.modl.voice.recording;

import gg.modl.voice.format.OpusTrackInfo;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceLimits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UtteranceSegmenterTest {
    private static final UUID WATCHED = TestVoice.uuid(1);
    private static final UUID OTHER = TestVoice.uuid(2);

    @TempDir
    Path directory;

    @Test
    void anUtteranceBecomesOneSegmentAfterItsPauseAndOnlyForWatchedSpeakers() throws Exception {
        VoicePolicy liveOnly = VoicePolicy.builder().evidenceEnabled(false).bufferEveryone(true).windowSeconds(120).build();
        VoiceRecorder recorder = TestVoice.recorder(liveOnly, TestVoice.share(32 * TestVoice.MIB), directory, new AtomicLong());
        recorder.noticed(WATCHED, "Watched");
        recorder.noticed(OTHER, "Other");
        recorder.watched(Collections.singleton(WATCHED));
        UtteranceSegmenter segmenter = recorder.segmenter();
        long t = TestVoice.START_MS;
        TestVoice.speak(recorder, WATCHED, t, t + 4_000, VoicePacketFlags.NONE);
        TestVoice.speak(recorder, WATCHED, t + 6_000, t + 11_000, VoicePacketFlags.NONE);
        TestVoice.speak(recorder, OTHER, t, t + 11_000, VoicePacketFlags.NONE);

        assertTrue(segmenter.poll(t + 11_000).isEmpty());
        List<VoiceSegment> segments = segmenter.poll(t + 13_000);

        assertEquals(1, segments.size());
        VoiceSegment segment = segments.get(0);
        assertEquals(WATCHED, segment.getSpeaker());
        assertEquals(t, segment.getStartedAtMs());
        assertEquals(11_000, segment.getDurationMs());
        assertEquals(List.of(new TimeSpan(0, 4_000), new TimeSpan(6_000, 11_000)), segment.getSpans());
        OpusTrackInfo info = VoiceClipScan.scanSegment(segment.getOggOpus(), 0, segment.getOggOpus().length, VoiceLimits.MAX_PLASMO_PACKET_BYTES);
        assertEquals(11_000, info.durationMs());
        assertTrue(info.packets() >= 450);
        assertTrue(segmenter.poll(t + 20_000).isEmpty());
        recorder.close();
    }

    @Test
    void continuousSpeechIsCutAtThirtySeconds() throws Exception {
        VoiceRecorder recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, new AtomicLong());
        recorder.noticed(WATCHED, "Watched");
        recorder.watched(Collections.singleton(WATCHED));
        UtteranceSegmenter segmenter = recorder.segmenter();
        long t = TestVoice.START_MS;
        TestVoice.speak(recorder, WATCHED, t, t + 45_000, VoicePacketFlags.NONE);

        List<VoiceSegment> first = segmenter.poll(t + 45_000);

        assertEquals(1, first.size());
        assertEquals(30_000, first.get(0).getDurationMs());
        assertTrue(first.get(0).getOggOpus().length <= VoiceLimits.MAX_SEGMENT_BYTES);
        List<VoiceSegment> second = segmenter.poll(t + 47_000);
        assertEquals(1, second.size());
        assertEquals(t + 30_000, second.get(0).getStartedAtMs());
        recorder.close();
    }
}
