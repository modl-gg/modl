package gg.modl.voice.recording;

import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.voice.format.OpusTrackInfo;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceLimits;
import gg.modl.voice.format.VoicePacketFlags;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
        recorder.noticed(WATCHED, "Watched", TestVoice.START_MS);
        recorder.noticed(OTHER, "Other", TestVoice.START_MS);
        recorder.watched(Collections.singleton(WATCHED), false);
        UtteranceSegmenter segmenter = recorder.segmenter();
        long t = TestVoice.START_MS;
        TestVoice.speak(recorder, WATCHED, t, t + 4_000, VoicePacketFlags.NONE);
        TestVoice.speak(recorder, WATCHED, t + 6_000, t + 11_000, VoicePacketFlags.NONE);
        TestVoice.speak(recorder, OTHER, t, t + 11_000, VoicePacketFlags.NONE);

        assertTrue(segmenter.poll(t + 11_000).isEmpty());
        List<VoiceSegment> segments = segmenter.poll(t + 13_000);

        assertEquals(1, segments.size());
        VoiceSegment segment = segments.get(0);
        assertEquals(WATCHED, segment.speaker());
        assertEquals(t, segment.startedAtMs());
        assertEquals(11_000, segment.durationMs());
        assertEquals(List.of(new TimeSpan(0, 4_000), new TimeSpan(6_000, 11_000)), segment.spans());
        OpusTrackInfo info = scan(segment);
        assertEquals(11_000, info.durationMs());
        assertTrue(info.packets() >= 450);
        assertTrue(segmenter.poll(t + 20_000).isEmpty());
        recorder.close();
    }

    @Test
    void continuousSpeechIsCutAtThirtySeconds() throws Exception {
        VoiceRecorder recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, new AtomicLong());
        recorder.noticed(WATCHED, "Watched", TestVoice.START_MS);
        recorder.watched(Collections.singleton(WATCHED), false);
        UtteranceSegmenter segmenter = recorder.segmenter();
        long t = TestVoice.START_MS;
        TestVoice.speak(recorder, WATCHED, t, t + 45_000, VoicePacketFlags.NONE);

        List<VoiceSegment> first = segmenter.poll(t + 45_000);

        assertEquals(1, first.size());
        assertEquals(30_000, first.get(0).durationMs());
        assertTrue(first.get(0).oggOpusBytes() <= VoiceLimits.MAX_SEGMENT_BYTES);
        List<VoiceSegment> second = segmenter.poll(t + 47_000);
        assertEquals(1, second.size());
        assertEquals(t + 30_000, second.get(0).startedAtMs());
        recorder.close();
    }

    @Test
    void continuousSpeechIsCutBeforeAShortWindowEvictsIt() throws Exception {
        VoiceRecorder recorder = TestVoice.recorder(TestVoice.evidence(30), TestVoice.share(32 * TestVoice.MIB), directory, new AtomicLong());
        recorder.noticed(WATCHED, "Watched", TestVoice.START_MS);
        recorder.watched(Collections.singleton(WATCHED), false);
        UtteranceSegmenter segmenter = recorder.segmenter();
        long t = TestVoice.START_MS;
        TestVoice.speak(recorder, WATCHED, t, t + 25_000, VoicePacketFlags.NONE);

        List<VoiceSegment> segments = segmenter.poll(t + 25_000);

        assertEquals(1, segments.size());
        assertEquals(t, segments.get(0).startedAtMs());
        assertEquals(25_000, segments.get(0).durationMs());
        recorder.close();
    }

    @Test
    void theConfiguredLengthsDecideWhenAnUtteranceIsLongEnoughAndWhereItIsCut() throws Exception {
        VoiceRecorder recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, new AtomicLong());
        recorder.noticed(WATCHED, "Watched", TestVoice.START_MS);
        recorder.watched(Collections.singleton(WATCHED), false);
        UtteranceSegmenter segmenter = recorder.segmenter();
        segmenter.lengths(5_000, 15_000);
        long t = TestVoice.START_MS;
        TestVoice.speak(recorder, WATCHED, t, t + 20_000, VoicePacketFlags.NONE);

        List<VoiceSegment> cut = segmenter.poll(t + 20_000);
        List<VoiceSegment> rest = segmenter.poll(t + 22_000);

        assertEquals(1, cut.size());
        assertEquals(15_000, cut.get(0).durationMs());
        assertEquals(1, rest.size());
        assertEquals(t + 15_000, rest.get(0).startedAtMs());
        assertEquals(5_000, rest.get(0).durationMs());
        recorder.close();
    }

    @Test
    void aSpeakerWhoSwitchesBetweenMonoAndStereoGetsOneSegmentPerChannelCount() throws Exception {
        VoiceRecorder recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, new AtomicLong());
        recorder.noticed(WATCHED, "Watched", TestVoice.START_MS);
        recorder.watched(Collections.singleton(WATCHED), false);
        UtteranceSegmenter segmenter = recorder.segmenter();
        long t = TestVoice.START_MS;
        TestVoice.speak(recorder, WATCHED, t, t + 6_000, VoicePacketFlags.NONE);
        for (long at = t + 6_000; at < t + 11_000; at += 20) {
            byte[] packet = TestVoice.packet((int) at, 60);
            packet[0] = (byte) 0xFC;
            recorder.onPacket(WATCHED, packet, 0, packet.length, VoicePacketFlags.STEREO, at);
        }

        List<VoiceSegment> segments = segmenter.poll(t + 13_000);

        assertEquals(2, segments.size());
        VoiceSegment mono = segments.get(0);
        VoiceSegment stereo = segments.get(1);
        assertEquals(1, mono.channels());
        assertEquals(2, stereo.channels());
        assertEquals(List.of(new TimeSpan(0, 6_000)), mono.spans());
        assertEquals(List.of(new TimeSpan(6_000, 11_000)), stereo.spans());
        assertEquals(2, scan(stereo).channels());
        assertTrue(scan(stereo).packets() >= 250);
        recorder.close();
    }

    @Test
    void aSegmentHoldsItsBytesOnTheShareUntilItIsClosed() throws Exception {
        EvidenceShare share = TestVoice.share(32 * TestVoice.MIB);
        VoiceRecorder recorder = TestVoice.recorder(TestVoice.evidence(120), share, directory, new AtomicLong());
        recorder.noticed(WATCHED, "Watched", TestVoice.START_MS);
        recorder.watched(Collections.singleton(WATCHED), false);
        UtteranceSegmenter segmenter = recorder.segmenter();
        long t = TestVoice.START_MS;
        TestVoice.speak(recorder, WATCHED, t, t + 11_000, VoicePacketFlags.NONE);

        List<VoiceSegment> segments = segmenter.poll(t + 13_000);

        assertEquals(1, segments.size());
        VoiceSegment segment = segments.get(0);
        assertEquals(segment.oggOpusBytes(), share.reservedBytes());
        segment.close();
        segment.close();
        assertEquals(0, share.reservedBytes());
        assertThrows(IllegalStateException.class, segment::oggOpus);
        recorder.close();
    }

    @Test
    void aSegmentWhoseBytesDoNotFitTheShareSaysThatRoomRanOut() throws Exception {
        EvidenceShare share = TestVoice.share(32 * TestVoice.MIB);
        VoiceRecorder recorder = TestVoice.recorder(TestVoice.evidence(120), share, directory, new AtomicLong(TestVoice.START_MS));
        recorder.noticed(WATCHED, "Watched", TestVoice.START_MS);
        recorder.watched(Collections.singleton(WATCHED), false);
        UtteranceSegmenter segmenter = recorder.segmenter();
        long t = TestVoice.START_MS;
        TestVoice.speak(recorder, WATCHED, t, t + 11_000, VoicePacketFlags.NONE);
        long held = share.limitBytes() - 1_024;
        assertTrue(share.reserve(held));
        assertFalse(recorder.ranOutOfRoomSince(Long.MIN_VALUE + 1));

        assertTrue(segmenter.poll(t + 13_000).isEmpty());

        assertTrue(recorder.ranOutOfRoomSince(TestVoice.START_MS));
        assertEquals(held, share.reservedBytes());
        share.releaseReservation(held);
        recorder.close();
    }

    @Test
    void speechFromBeforeTheWatchIsNeverSent() {
        AtomicLong clock = new AtomicLong(TestVoice.START_MS);
        try (VoiceRecorder recorder = watching(clock)) {
            long t = TestVoice.START_MS;
            TestVoice.speak(recorder, WATCHED, t, t + 60_000, VoicePacketFlags.NONE);
            clock.set(t + 60_000);
            recorder.watched(Collections.singleton(WATCHED), false);
            TestVoice.speak(recorder, WATCHED, t + 60_000, t + 71_000, VoicePacketFlags.NONE);

            List<VoiceSegment> segments = recorder.segmenter().poll(t + 73_000);

            assertEquals(1, segments.size());
            assertEquals(t + 60_000, segments.get(0).startedAtMs());
            assertEquals(11_000, segments.get(0).durationMs());
        }
    }

    @Test
    void aBurstRightAfterTheWatchNeverReachesBeforeIt() {
        AtomicLong clock = new AtomicLong(TestVoice.START_MS);
        try (VoiceRecorder recorder = watching(clock)) {
            long t = TestVoice.START_MS;
            recorder.watched(Collections.singleton(WATCHED), false);
            burst(recorder, 10, t + 60);
            burst(recorder, 10, t + 2_000);

            List<VoiceSegment> segments = recorder.segmenter().poll(t + 12_000);

            assertEquals(1, segments.size());
            assertEquals(t, segments.get(0).startedAtMs());
            assertEquals(List.of(new TimeSpan(0, 200), new TimeSpan(1_820, 2_020)), segments.get(0).spans());
        }
    }

    @Test
    void aPlayerWhoIsWatchedAgainIsNotSentTwice() {
        AtomicLong clock = new AtomicLong(TestVoice.START_MS);
        try (VoiceRecorder recorder = watching(clock)) {
            long t = TestVoice.START_MS;
            recorder.watched(Collections.singleton(WATCHED), false);
            TestVoice.speak(recorder, WATCHED, t, t + 11_000, VoicePacketFlags.NONE);
            assertEquals(1, recorder.segmenter().poll(t + 13_000).size());

            clock.set(t + 14_000);
            recorder.watched(Collections.<UUID>emptySet(), false);
            assertTrue(recorder.segmenter().poll(t + 14_000).isEmpty());
            recorder.watched(Collections.singleton(WATCHED), false);

            assertTrue(recorder.segmenter().poll(t + 60_000).isEmpty());
        }
    }

    @Test
    void whileEveryoneIsWatchedTheFirstWordsAfterTheNoticeAreKept() {
        AtomicLong clock = new AtomicLong(TestVoice.START_MS);
        try (VoiceRecorder recorder = watching(clock)) {
            long t = TestVoice.START_MS;
            recorder.watched(Collections.<UUID>emptySet(), true);
            recorder.noticed(OTHER, "Other", t + 5_000);
            TestVoice.speak(recorder, OTHER, t + 5_000, t + 16_000, VoicePacketFlags.NONE);
            clock.set(t + 17_000);
            recorder.watched(Collections.<UUID>emptySet(), true);

            List<VoiceSegment> segments = recorder.segmenter().poll(t + 18_000);

            assertEquals(1, segments.size());
            assertEquals(OTHER, segments.get(0).speaker());
            assertEquals(t + 5_000, segments.get(0).startedAtMs());
            assertEquals(11_000, segments.get(0).durationMs());
        }
    }

    @Test
    void theLastWordsOfAPlayerWhoLeavesAreSentAtTheNextPollAndNeverAgain() {
        AtomicLong clock = new AtomicLong(TestVoice.START_MS);
        try (VoiceRecorder recorder = watching(clock)) {
            long t = TestVoice.START_MS;
            recorder.watched(Collections.singleton(WATCHED), false);
            TestVoice.speak(recorder, WATCHED, t, t + 3_000, VoicePacketFlags.NONE);
            recorder.departed(WATCHED, t + 3_000);
            recorder.watched(Collections.<UUID>emptySet(), false);

            List<VoiceSegment> segments = recorder.segmenter().poll(t + 3_100);

            assertEquals(1, segments.size());
            assertEquals(t, segments.get(0).startedAtMs());
            assertEquals(3_000, segments.get(0).durationMs());
            assertTrue(recorder.segmenter().poll(t + 4_100).isEmpty());
        }
    }

    @Test
    void aQuickRejoinContinuesAfterTheLastWords() {
        AtomicLong clock = new AtomicLong(TestVoice.START_MS);
        try (VoiceRecorder recorder = watching(clock)) {
            long t = TestVoice.START_MS;
            recorder.watched(Collections.singleton(WATCHED), false);
            TestVoice.speak(recorder, WATCHED, t, t + 3_000, VoicePacketFlags.NONE);
            recorder.departed(WATCHED, t + 3_000);
            recorder.noticed(WATCHED, "Watched", t + 3_500);
            TestVoice.speak(recorder, WATCHED, t + 4_000, t + 15_000, VoicePacketFlags.NONE);

            List<VoiceSegment> segments = recorder.segmenter().poll(t + 17_000);

            assertEquals(2, segments.size());
            assertEquals(3_000, segments.get(0).durationMs());
            assertEquals(t + 4_000, segments.get(1).startedAtMs());
            assertEquals(11_000, segments.get(1).durationMs());
        }
    }

    @Test
    void moreThanOneSegmentOfOwedSpeechIsSplitAtTheLongestLength() {
        AtomicLong clock = new AtomicLong(TestVoice.START_MS);
        try (VoiceRecorder recorder = watching(clock)) {
            long t = TestVoice.START_MS;
            recorder.watched(Collections.singleton(WATCHED), false);
            TestVoice.speak(recorder, WATCHED, t, t + 70_000, VoicePacketFlags.NONE);
            recorder.departed(WATCHED, t + 70_000);

            List<VoiceSegment> segments = recorder.segmenter().poll(t + 70_500);

            assertEquals(3, segments.size());
            assertEquals(30_000, segments.get(0).durationMs());
            assertEquals(t + 30_000, segments.get(1).startedAtMs());
            assertEquals(30_000, segments.get(1).durationMs());
            assertEquals(t + 60_000, segments.get(2).startedAtMs());
            assertEquals(10_000, segments.get(2).durationMs());
        }
    }

    @Test
    void anExemptPlayerOwesNothingWhenTheyLeave() {
        AtomicLong clock = new AtomicLong(TestVoice.START_MS);
        try (VoiceRecorder recorder = watching(clock)) {
            long t = TestVoice.START_MS;
            recorder.watched(Collections.singleton(WATCHED), false);
            TestVoice.speak(recorder, WATCHED, t, t + 3_000, VoicePacketFlags.NONE);
            recorder.exempt(WATCHED, true);
            recorder.departed(WATCHED, t + 3_000);

            assertTrue(recorder.segmenter().poll(t + 3_100).isEmpty());
        }
    }

    private VoiceRecorder watching(AtomicLong clock) {
        VoiceRecorder recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        recorder.noticed(WATCHED, "Watched", TestVoice.START_MS);
        return recorder;
    }

    private static void burst(VoiceRecorder recorder, int packets, long atMs) {
        for (int i = 0; i < packets; i++) {
            byte[] packet = TestVoice.packet(i, 60);
            recorder.onPacket(WATCHED, packet, 0, packet.length, VoicePacketFlags.NONE, atMs);
        }
    }

    private static OpusTrackInfo scan(VoiceSegment segment) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        segment.writeOggOpus(out);
        byte[] ogg = out.toByteArray();
        assertEquals(segment.oggOpusBytes(), ogg.length);
        assertTrue(segment.oggOpus().isReadOnly());
        return VoiceClipScan.scanSegment(ogg, 0, ogg.length, VoiceLimits.MAX_PLASMO_PACKET_BYTES);
    }
}
