package gg.modl.voice.recording;

import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.ScannedVoiceClip;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceLimits;
import gg.modl.voice.format.VoicePacketFlags;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceRecorderTest {
    private static final UUID TARGET = TestVoice.uuid(1);
    private static final UUID REPORTER = TestVoice.uuid(2);
    private static final UUID BYSTANDER = TestVoice.uuid(3);
    private static final UUID FAR_AWAY = TestVoice.uuid(4);

    @TempDir
    Path directory;
    private final AtomicLong clock = new AtomicLong(TestVoice.START_MS);
    private VoiceRecorder recorder;

    @AfterEach
    void close() {
        if (recorder != null) recorder.close();
    }

    @Test
    void aReporterCaptureHoldsTheTargetSpansTheReporterHeardTheirOwnTrackAndContextTheyHeard() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        for (UUID uuid : new UUID[] {TARGET, REPORTER, BYSTANDER, FAR_AWAY}) recorder.noticed(uuid, TestVoice.name(uuid), TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t + 1_000, t + 4_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, TARGET, t + 1_000, t + 2_500, REPORTER, BYSTANDER);
        TestVoice.sample(recorder, TARGET, t + 3_000, t + 4_000, BYSTANDER);
        TestVoice.speak(recorder, TARGET, t + 6_000, t + 7_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, TARGET, t + 6_000, t + 7_000, FAR_AWAY);
        TestVoice.speak(recorder, REPORTER, t + 8_000, t + 9_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, REPORTER, t + 8_000, t + 9_000, TARGET);
        TestVoice.speak(recorder, BYSTANDER, t + 10_000, t + 11_000, VoicePacketFlags.WHISPER);
        TestVoice.sample(recorder, BYSTANDER, t + 10_000, t + 11_000, REPORTER, TARGET);
        TestVoice.speak(recorder, FAR_AWAY, t + 12_000, t + 13_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, FAR_AWAY, t + 12_000, t + 13_000, TARGET);
        long until = t + 20_000;

        assertTrue(recorder.offersCapture(REPORTER, TARGET, until));
        assertFalse(recorder.offersCapture(FAR_AWAY, REPORTER, until));
        VoiceCapture capture = recorder.capture(TestVoice.spec(TARGET, CaptureView.REPORTER, until, 30).reporter(REPORTER).build()).get(10, TimeUnit.SECONDS);

        CapturedVoiceClip clip = capture.getClip();
        assertNotNull(clip, String.valueOf(capture.getRefusal()));
        ScannedVoiceClip scanned = VoiceClipScan.scan(Files.readAllBytes(clip.getFile()));
        VoiceClipManifest manifest = scanned.manifest();
        assertEquals(manifest, clip.getManifest());
        assertEquals(3, manifest.getTracksCount());
        VoiceTrack target = manifest.getTracks(0);
        assertEquals(VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, target.getRole());
        assertEquals(1, target.getSpansCount());
        assertEquals(11_000, target.getSpans(0).getStartMs());
        assertEquals(13_000, target.getSpans(0).getEndMs());
        assertEquals(100, target.getPacketCount());
        assertEquals(VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, manifest.getTracks(1).getRole());
        assertEquals(REPORTER.toString(), manifest.getTracks(1).getSpeakerUuid());
        VoiceTrack context = manifest.getTracks(2);
        assertEquals(BYSTANDER.toString(), context.getSpeakerUuid());
        assertTrue(context.getSpans(0).getWhisper());
        assertEquals(30_000, manifest.getDurationMs());
        assertEquals(until - 30_000, manifest.getClipStartedAtMs());
        assertFalse(Files.exists(clip.getFile().resolveSibling(clip.getClipId() + ".modlvoice.partial")));
    }

    @Test
    void aReporterWhoHeardNothingGetsNoClip() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        recorder.noticed(REPORTER, "Reporter", TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t, t + 2_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, TARGET, t, t + 2_000, BYSTANDER);

        assertFalse(recorder.offersCapture(REPORTER, TARGET, t + 3_000));
        VoiceCapture capture = recorder.capture(TestVoice.spec(TARGET, CaptureView.REPORTER, t + 3_000, 30).reporter(REPORTER).build()).get(10, TimeUnit.SECONDS);
        assertEquals(VoiceCapture.Refusal.NOT_HEARD, capture.getRefusal());
    }

    @Test
    void heardSpeechIsTheTargetSpeechInsideTheSpansTheListenerHeard() {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        recorder.noticed(REPORTER, "Reporter", TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t + 1_000, t + 4_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, TARGET, t + 1_000, t + 2_500, REPORTER);

        List<TimeSpan> heard = recorder.heardSpeech(REPORTER, TARGET, t, t + 10_000);

        assertFalse(heard.isEmpty());
        assertTrue(heard.get(0).startMs() >= t + 1_000);
        assertTrue(heard.get(heard.size() - 1).endMs() <= t + 4_000);
        assertTrue(recorder.heardSpeech(BYSTANDER, TARGET, t, t + 10_000).isEmpty());
        assertTrue(recorder.heardSpeech(REPORTER, BYSTANDER, t, t + 10_000).isEmpty());
        assertTrue(recorder.heardSpeech(REPORTER, TARGET, t + 5_000, t + 5_000).isEmpty());
    }

    @Test
    void forgettingASpeakerAlsoForgetsTheirExemption() {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        recorder.exempt(TARGET, true);
        assertTrue(recorder.isExempt(TARGET));

        recorder.forget(TARGET);
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t, t + 2_000, VoicePacketFlags.NONE);

        assertFalse(recorder.isExempt(TARGET));
        assertTrue(recorder.buffers(TARGET));
    }

    @Test
    void onlyANoticedSpeakerWithARingAndNoExemptionIsBuffered() {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t, t + 1_000, VoicePacketFlags.NONE);

        assertTrue(recorder.buffers(TARGET));
        assertFalse(recorder.buffers(BYSTANDER));
        recorder.exempt(TARGET, true);
        assertFalse(recorder.buffers(TARGET));
    }

    @Test
    void aConversationCaptureTakesTheWholeTargetTrackAndTheSpeakersAroundTheTarget() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        for (UUID uuid : new UUID[] {TARGET, REPORTER, BYSTANDER, FAR_AWAY}) recorder.noticed(uuid, TestVoice.name(uuid), TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t, t + 2_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, TARGET, t, t + 2_000, BYSTANDER);
        TestVoice.speak(recorder, BYSTANDER, t + 3_000, t + 4_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, BYSTANDER, t + 3_000, t + 4_000, TARGET);
        TestVoice.speak(recorder, REPORTER, t + 5_000, t + 6_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, REPORTER, t + 5_000, t + 6_000, FAR_AWAY);
        TestVoice.speak(recorder, FAR_AWAY, t + 7_000, t + 8_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, FAR_AWAY, t + 7_000, t + 8_000, REPORTER);

        VoiceCapture capture = recorder.capture(TestVoice.spec(TARGET, CaptureView.CONVERSATION, t + 10_000, 15).build()).get(10, TimeUnit.SECONDS);

        CapturedVoiceClip clip = capture.getClip();
        assertNotNull(clip, String.valueOf(capture.getRefusal()));
        VoiceClipManifest manifest = clip.getManifest();
        assertEquals(2, manifest.getTracksCount());
        assertEquals(TARGET.toString(), manifest.getTracks(0).getSpeakerUuid());
        assertEquals(2_000, manifest.getTracks(0).getSpeechMs());
        assertEquals(BYSTANDER.toString(), manifest.getTracks(1).getSpeakerUuid());
        assertEquals(VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, manifest.getTracks(1).getRole());
        assertTrue(manifest.getAudienceCount() > 0);
        assertEquals(0b10, manifest.getAudience(0).getListenerTracks());
    }

    @Test
    void playersWithoutTheNoticeOrWithAnExemptionAreNeverBuffered() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        TestVoice.speak(recorder, TARGET, t, t + 1_000, VoicePacketFlags.NONE);
        assertEquals(0, recorder.bufferedSpeakers());

        recorder.noticed(REPORTER, "Reporter", TestVoice.START_MS);
        recorder.exempt(REPORTER, true);
        TestVoice.speak(recorder, REPORTER, t, t + 1_000, VoicePacketFlags.NONE);
        assertEquals(0, recorder.bufferedSpeakers());
        assertEquals(VoiceCapture.Refusal.EXEMPT,
                recorder.capture(TestVoice.spec(REPORTER, CaptureView.TARGET_ONLY, t + 2_000, 10).build()).get().getRefusal());
        assertEquals(VoiceCapture.Refusal.NOT_BUFFERED,
                recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 2_000, 10).build()).get().getRefusal());
    }

    @Test
    void aReporterViewIsRefusedForAnyReasonButAReport() {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        CaptureSpec staff = TestVoice.spec(TARGET, CaptureView.REPORTER, TestVoice.START_MS + 2_000, 10).reporter(REPORTER)
                .reason(VoiceCaptureReason.VOICE_CAPTURE_REASON_STAFF).build();

        assertThrows(IllegalArgumentException.class, () -> recorder.capture(staff));
    }

    @Test
    void withEvidenceOffOnlyWatchedSpeakersAreBufferedAndNothingIsCaptured() throws Exception {
        VoicePolicy off = VoicePolicy.builder().evidenceEnabled(false).bufferEveryone(true).windowSeconds(60).build();
        recorder = TestVoice.recorder(off, TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        recorder.noticed(REPORTER, "Reporter", TestVoice.START_MS);
        recorder.watched(Collections.singleton(TARGET), false);
        TestVoice.speak(recorder, TARGET, t, t + 1_000, VoicePacketFlags.NONE);
        TestVoice.speak(recorder, REPORTER, t, t + 1_000, VoicePacketFlags.NONE);

        assertEquals(1, recorder.bufferedSpeakers());
        assertEquals(VoiceCapture.Refusal.DISABLED,
                recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 2_000, 10).build()).get().getRefusal());
    }

    @Test
    void theRingOfALiveOnlySpeakerSurvivesMaintenanceUntilTheLastWordsAreSent() {
        VoicePolicy off = VoicePolicy.builder().evidenceEnabled(false).bufferEveryone(true).windowSeconds(60).build();
        recorder = TestVoice.recorder(off, TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", t);
        recorder.watched(Collections.singleton(TARGET), false);
        TestVoice.speak(recorder, TARGET, t, t + 3_000, VoicePacketFlags.NONE);
        recorder.departed(TARGET, t + 3_000);
        recorder.watched(Collections.<UUID>emptySet(), false);

        recorder.maintain(t + 3_500);
        assertEquals(1, recorder.bufferedSpeakers());

        assertEquals(1, recorder.segmenter().poll(t + 4_000).size());
        recorder.maintain(t + 4_500);
        assertEquals(0, recorder.bufferedSpeakers());
    }

    @Test
    void switchingLiveVoiceOffForgetsTheLastWords() {
        VoicePolicy off = VoicePolicy.builder().evidenceEnabled(false).bufferEveryone(true).windowSeconds(60).build();
        recorder = TestVoice.recorder(off, TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", t);
        recorder.watched(Collections.singleton(TARGET), false);
        TestVoice.speak(recorder, TARGET, t, t + 3_000, VoicePacketFlags.NONE);
        recorder.departed(TARGET, t + 3_000);

        recorder.forgetOwedSpeech();
        recorder.maintain(t + 3_500);

        assertEquals(0, recorder.bufferedSpeakers());
        assertTrue(recorder.segmenter().poll(t + 4_000).isEmpty());
    }

    @Test
    void aBurstAfterAStallKeepsItsWholeSpeechInTheClip() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", t);
        for (int i = 0; i < 10; i++) {
            byte[] packet = TestVoice.packet(i, 60);
            recorder.onPacket(TARGET, packet, 0, packet.length, VoicePacketFlags.NONE, t + 1_000);
        }

        CapturedVoiceClip clip = recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 2_000, 10).build()).get().getClip();

        VoiceTrack target = clip.getManifest().getTracks(0);
        assertEquals(10, target.getPacketCount());
        assertEquals(200, target.getSpeechMs());
        assertEquals(1, target.getSpansCount());
        assertEquals(8_820, target.getSpans(0).getStartMs());
        assertEquals(9_020, target.getSpans(0).getEndMs());
        VoiceClipScan.scan(Files.readAllBytes(clip.getFile()));
    }

    @Test
    void aWriteThatRunsOutOfMemoryStillAnswersAndLeavesNothingBehind() throws Exception {
        EvidenceShare share = TestVoice.share(32 * TestVoice.MIB);
        VoiceOutput exhausted = new VoiceOutput() {
            @Override
            public Path directory() {
                return directory;
            }

            @Override
            public OutputStream create(Path file) throws IOException {
                Files.createFile(file);
                throw new OutOfMemoryError("no heap");
            }
        };
        recorder = new VoiceRecorder(TestVoice.evidence(120), share, exhausted, Logger.getAnonymousLogger(), clock::get);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", t);
        TestVoice.speak(recorder, TARGET, t, t + 1_000, VoicePacketFlags.NONE);

        VoiceCapture capture = recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 2_000, 10).build()).get(10, TimeUnit.SECONDS);

        assertEquals(VoiceCapture.Refusal.WRITE_FAILED, capture.getRefusal());
        try (Stream<Path> files = Files.list(directory)) {
            assertEquals(0, files.count());
        }
        assertEquals(0, share.reservedBytes());
    }

    @Test
    void aDepartedSpeakerIsStillCapturedWithinTheWindowAndForgottenAfterIt() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(60), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t, t + 1_000, VoicePacketFlags.NONE);
        recorder.departed(TARGET, t + 1_000);
        recorder.maintain(t + 30_000);

        assertNotNull(recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 30_000, 60).build()).get().getClip());

        recorder.maintain(t + 62_000);
        assertEquals(0, recorder.bufferedSpeakers());
        assertEquals(VoiceCapture.Refusal.NOT_BUFFERED,
                recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 62_000, 60).build()).get().getRefusal());
    }

    @Test
    void departedRingsAreShedFirstWhenANewSpeakerNeedsRoom() {
        EvidenceShare share = TestVoice.share(3L * Slab.BYTES);
        recorder = TestVoice.recorder(TestVoice.evidence(60), share, directory, clock);
        long t = TestVoice.START_MS;
        UUID departed = TestVoice.uuid(10);
        UUID quiet = TestVoice.uuid(11);
        UUID staff = TestVoice.uuid(12);
        UUID newcomer = TestVoice.uuid(13);
        for (UUID uuid : new UUID[] {departed, quiet, staff, newcomer}) recorder.noticed(uuid, TestVoice.name(uuid), TestVoice.START_MS);
        recorder.rank(staff, BufferRank.STAFF);
        TestVoice.speak(recorder, quiet, t, t + 200, VoicePacketFlags.NONE);
        TestVoice.speak(recorder, departed, t + 200, t + 400, VoicePacketFlags.NONE);
        TestVoice.speak(recorder, staff, t + 400, t + 600, VoicePacketFlags.NONE);
        recorder.departed(departed, t + 600);
        recorder.rank(newcomer, BufferRank.REPORTED);

        TestVoice.speak(recorder, newcomer, t + 700, t + 800, VoicePacketFlags.NONE);

        assertNull(recorder.speaker(departed).ring());
        assertNotNull(recorder.speaker(quiet).ring());
        assertNotNull(recorder.speaker(staff).ring());
        assertNotNull(recorder.speaker(newcomer).ring());
        assertTrue(share.usedBytes() <= share.limitBytes());
    }

    @Test
    void aNewSpeakerTakesRoomFromTheLongestBufferOfTheirRankWhenTheShareIsFull() {
        EvidenceShare share = TestVoice.share(6L * Slab.BYTES);
        recorder = TestVoice.recorder(TestVoice.evidence(300), share, directory, clock);
        long t = TestVoice.START_MS;
        UUID staff = TestVoice.uuid(30);
        UUID talkative = TestVoice.uuid(31);
        UUID newcomer = TestVoice.uuid(32);
        for (UUID uuid : new UUID[] {staff, talkative, newcomer}) recorder.noticed(uuid, TestVoice.name(uuid), TestVoice.START_MS);
        recorder.rank(staff, BufferRank.STAFF);
        TestVoice.speak(recorder, staff, t, t + 50_000, VoicePacketFlags.NONE);
        TestVoice.speak(recorder, talkative, t, t + 100_000, VoicePacketFlags.NONE);
        int staffSlabs = recorder.speaker(staff).ring().slabCount();

        TestVoice.speak(recorder, newcomer, t + 100_000, t + 104_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, newcomer, t + 100_000, t + 104_000, REPORTER);

        assertTrue(recorder.offersCapture(REPORTER, newcomer, t + 104_000));
        assertNotNull(recorder.speaker(talkative).ring());
        assertEquals(staffSlabs, recorder.speaker(staff).ring().slabCount());
        assertTrue(recorder.speaker(newcomer).ring().slabCount() > 0);
    }

    @Test
    void speakersOfOneRankSettleOnEqualBuffersWhenTheShareIsFull() {
        EvidenceShare share = TestVoice.share(8L * Slab.BYTES);
        recorder = TestVoice.recorder(TestVoice.evidence(300), share, directory, clock);
        long t = TestVoice.START_MS;
        UUID early = TestVoice.uuid(33);
        UUID late = TestVoice.uuid(34);
        recorder.noticed(early, TestVoice.name(early), TestVoice.START_MS);
        recorder.noticed(late, TestVoice.name(late), TestVoice.START_MS);
        TestVoice.speak(recorder, early, t, t + 140_000, VoicePacketFlags.NONE);

        TestVoice.speak(recorder, late, t + 140_000, t + 280_000, VoicePacketFlags.NONE);

        int difference = recorder.speaker(early).ring().slabCount() - recorder.speaker(late).ring().slabCount();
        assertTrue(Math.abs(difference) <= 1, "difference " + difference);
        assertTrue(share.usedBytes() <= share.limitBytes());
    }

    @Test
    void aLowerLimitShedsTheLowestRanksWhole() {
        EvidenceShare share = TestVoice.share(8L * Slab.BYTES);
        recorder = TestVoice.recorder(TestVoice.evidence(60), share, directory, clock);
        long t = TestVoice.START_MS;
        UUID everyone = TestVoice.uuid(20);
        UUID staff = TestVoice.uuid(21);
        recorder.noticed(everyone, "Everyone", TestVoice.START_MS);
        recorder.noticed(staff, "Staff", TestVoice.START_MS);
        recorder.rank(staff, BufferRank.STAFF);
        TestVoice.speak(recorder, everyone, t, t + 1_000, VoicePacketFlags.NONE);
        TestVoice.speak(recorder, staff, t, t + 1_000, VoicePacketFlags.NONE);

        share.request(Slab.BYTES);
        recorder.maintain(t + 1_000);

        assertNull(recorder.speaker(everyone).ring());
        assertNotNull(recorder.speaker(staff).ring());
        assertTrue(share.usedBytes() <= share.limitBytes());
    }

    @Test
    void theWriterAcceptsAtMostTwoPendingCaptures() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        VoiceOutput blocking = new VoiceOutput() {
            @Override
            public Path directory() {
                return directory;
            }

            @Override
            public OutputStream create(Path file) throws IOException {
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return Files.newOutputStream(file);
            }
        };
        recorder = new VoiceRecorder(TestVoice.evidence(120), TestVoice.share(64 * TestVoice.MIB), blocking, Logger.getAnonymousLogger(), clock::get);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t, t + 60_000, VoicePacketFlags.NONE);
        List<CompletableFuture<VoiceCapture>> captures = new ArrayList<>();
        for (int i = 0; i < 8; i++) captures.add(recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 60_000, 60).build()));
        release.countDown();
        int written = 0;
        int busy = 0;
        for (CompletableFuture<VoiceCapture> capture : captures) {
            VoiceCapture result = capture.get(10, TimeUnit.SECONDS);
            if (result.getClip() != null) written++;
            if (result.getRefusal() == VoiceCapture.Refusal.WRITER_BUSY) busy++;
        }
        assertEquals(VoiceRecorder.MAX_PENDING_CAPTURES, written);
        assertEquals(8 - VoiceRecorder.MAX_PENDING_CAPTURES, busy);
    }

    @Test
    void stereoPacketsOfASpeakerGoToTheirOwnStereoTrack() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t, t + 1_000, VoicePacketFlags.NONE);
        for (long at = t + 2_000; at < t + 3_000; at += 20) {
            byte[] packet = TestVoice.packet((int) at, 60);
            packet[0] = (byte) 0xFC;
            recorder.onPacket(TARGET, packet, 0, packet.length, VoicePacketFlags.STEREO, at);
        }

        VoiceClipManifest manifest = recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 4_000, 10).build()).get().getClip().getManifest();

        assertEquals(2, manifest.getTracksCount());
        VoiceTrack mono = manifest.getTracks(0);
        VoiceTrack stereo = manifest.getTracks(1);
        assertEquals(1, mono.getChannels());
        assertEquals(2, stereo.getChannels());
        assertEquals(VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, stereo.getRole());
        assertEquals(1, mono.getSpansCount());
        assertEquals(6_000, mono.getSpans(0).getStartMs());
        assertEquals(7_000, mono.getSpans(0).getEndMs());
        assertEquals(1_000, mono.getSpeechMs());
        assertEquals(1, stereo.getSpansCount());
        assertEquals(8_000, stereo.getSpans(0).getStartMs());
        assertEquals(9_000, stereo.getSpans(0).getEndMs());
        assertEquals(1_000, stereo.getSpeechMs());
    }

    @Test
    void audienceSamplesBelongToTheTrackThatSpokeAtTheirTime() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        recorder.noticed(BYSTANDER, "Bystander", TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t, t + 1_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, TARGET, t, t + 1_000, BYSTANDER);
        for (long at = t + 2_000; at < t + 3_000; at += 20) {
            byte[] packet = TestVoice.packet((int) at, 60);
            packet[0] = (byte) 0xFC;
            recorder.onPacket(TARGET, packet, 0, packet.length, VoicePacketFlags.STEREO, at);
        }
        TestVoice.sample(recorder, TARGET, t + 2_000, t + 3_000, BYSTANDER);

        VoiceClipManifest manifest = recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 4_000, 10).build()).get().getClip().getManifest();

        assertEquals(2, manifest.getAudienceCount());
        assertEquals(0, manifest.getAudience(0).getSpeakerIndex());
        assertEquals(6_000, manifest.getAudience(0).getAtMs());
        assertEquals(1, manifest.getAudience(1).getSpeakerIndex());
        assertEquals(8_000, manifest.getAudience(1).getAtMs());
    }

    @Test
    void aTargetWhosePacketsCannotBeDecryptedIsRefusedAsUnreadable() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        recorder.decryptor((data, offset, length) -> {
            throw new IOException("rotated key");
        });
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t, t + 1_000, VoicePacketFlags.ENCRYPTED);

        VoiceCapture capture = recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 2_000, 10).build()).get(10, TimeUnit.SECONDS);

        assertEquals(VoiceCapture.Refusal.UNREADABLE, capture.getRefusal());
        assertEquals(0, recorder.share().reservedBytes());
    }

    @Test
    void onlyTheDecryptedPacketsOfAPartlyReadableTargetCountAsSpeech() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        long readableUntil = t + 500;
        recorder.decryptor((data, offset, length) -> {
            if (data[offset + 1] == 0) throw new IOException("rotated key");
            byte[] plain = new byte[length];
            System.arraycopy(data, offset, plain, 0, length);
            return plain;
        });
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        for (long at = t; at < t + 1_000; at += 20) {
            byte[] packet = TestVoice.packet((int) at, 60);
            packet[1] = (byte) (at < readableUntil ? 1 : 0);
            recorder.onPacket(TARGET, packet, 0, packet.length, VoicePacketFlags.ENCRYPTED, at);
        }

        VoiceClipManifest manifest = recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 2_000, 10).build()).get().getClip().getManifest();

        VoiceTrack target = manifest.getTracks(0);
        assertEquals(25, target.getPacketCount());
        assertEquals(500, target.getSpeechMs());
        assertEquals(1, target.getSpansCount());
        assertEquals(8_000, target.getSpans(0).getStartMs());
        assertEquals(8_500, target.getSpans(0).getEndMs());
    }

    @Test
    void aReporterFarDownACrowdedListenerListStillHeardTheTarget() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        UUID[] crowd = new UUID[100];
        for (int i = 0; i < crowd.length; i++) crowd[i] = i == 70 ? REPORTER : TestVoice.uuid(1_000 + i);
        TestVoice.speak(recorder, TARGET, t, t + 2_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, TARGET, t, t + 2_000, crowd);

        assertTrue(recorder.offersCapture(REPORTER, TARGET, t + 3_000));
        VoiceCapture capture = recorder.capture(TestVoice.spec(TARGET, CaptureView.REPORTER, t + 3_000, 10).reporter(REPORTER).build()).get(10, TimeUnit.SECONDS);
        CapturedVoiceClip clip = capture.getClip();
        assertNotNull(clip, String.valueOf(capture.getRefusal()));
        assertEquals(VoiceLimits.MAX_LISTENERS_PER_SAMPLE, clip.getManifest().getAudience(0).getOutsideListeners());
    }

    @Test
    void anAudienceSampleKeepsItsTrueListenerCountPastTheStoredListeners() {
        EvidenceShare share = TestVoice.share(TestVoice.MIB);
        AudienceLog log = new AudienceLog(share);
        UUID[] crowd = new UUID[AudienceLog.MAX_STORED_LISTENERS + 88];
        for (int i = 0; i < crowd.length; i++) crowd[i] = TestVoice.uuid(2_000 + i);

        log.add(TestVoice.START_MS, crowd, crowd.length, VoiceRecorder.NO_GROUP);

        AudienceSample sample = log.between(TestVoice.START_MS, TestVoice.START_MS + 1).get(0);
        assertEquals(crowd.length, sample.listenerCount());
        assertTrue(sample.heardBy(crowd[0]));
        assertFalse(sample.heardBy(crowd[crowd.length - 1]));
        assertEquals(AudienceSample.OVERHEAD_BYTES + AudienceSample.BYTES_PER_LISTENER * AudienceLog.MAX_STORED_LISTENERS, share.liveBytes());
    }

    @Test
    void anAudienceSampleKeepsEveryDistinctListenerInAnyArrivalOrder() {
        EvidenceShare share = TestVoice.share(TestVoice.MIB);
        UUID[] listeners = new UUID[AudienceLog.MAX_STORED_LISTENERS];
        for (int i = 0; i < listeners.length; i++) listeners[i] = new UUID((i * 7_919L) % 97 - 48, i % 2 == 0 ? i : -i);
        listeners[listeners.length - 1] = listeners[3];
        Collections.shuffle(Arrays.asList(listeners), new Random(7));
        AudienceLog log = new AudienceLog(share);

        log.add(TestVoice.START_MS, listeners, listeners.length, VoiceRecorder.NO_GROUP);

        AudienceSample sample = log.between(TestVoice.START_MS, TestVoice.START_MS + 1).get(0);
        for (UUID listener : listeners) assertTrue(sample.heardBy(listener), listener.toString());
        assertFalse(sample.heardBy(new UUID(1_000, 1_000)));
        assertEquals(AudienceSample.OVERHEAD_BYTES + AudienceSample.BYTES_PER_LISTENER * (listeners.length - 1), share.liveBytes());
    }

    @Test
    void theRecorderOwnsOneSegmenter() {
        VoiceRecorder recorder = TestVoice.recorder(TestVoice.evidence(60), TestVoice.share(TestVoice.MIB), directory, new AtomicLong());

        assertSame(recorder.segmenter(), recorder.segmenter());
        recorder.close();
    }

    @Test
    void aRefusedSpeakerTriesAdmissionAtMostOncePerBackoffInterval() {
        EvidenceShare share = TestVoice.share(2L * Slab.BYTES);
        recorder = TestVoice.recorder(TestVoice.evidence(60), share, directory, clock);
        long t = TestVoice.START_MS;
        List<UUID> staff = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            UUID uuid = TestVoice.uuid(40 + i);
            recorder.noticed(uuid, TestVoice.name(uuid), TestVoice.START_MS);
            recorder.rank(uuid, BufferRank.STAFF);
            TestVoice.speak(recorder, uuid, t, t + 20, VoicePacketFlags.NONE);
            staff.add(uuid);
        }
        List<UUID> crowd = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            UUID uuid = TestVoice.uuid(50 + i);
            recorder.noticed(uuid, TestVoice.name(uuid), TestVoice.START_MS);
            crowd.add(uuid);
        }

        long firstTry = t + 100;
        long secondTry = firstTry + VoiceRecorder.ADMISSION_BACKOFF_MS;
        for (long attempt : new long[] {firstTry, secondTry}) {
            for (UUID uuid : crowd) {
                long tried = clock.incrementAndGet();
                TestVoice.speak(recorder, uuid, attempt, attempt + 20, VoicePacketFlags.NONE);
                assertTrue(recorder.ranOutOfRoomSince(tried));
                long backingOff = clock.incrementAndGet();
                TestVoice.speak(recorder, uuid, attempt + 20, attempt + VoiceRecorder.ADMISSION_BACKOFF_MS, VoicePacketFlags.NONE);
                assertFalse(recorder.ranOutOfRoomSince(backingOff));
            }
        }

        assertEquals(staff.size(), recorder.bufferedSpeakers());
        for (UUID uuid : crowd) assertNull(recorder.speaker(uuid).ring());
    }

    @Test
    void aRecorderThatRanOutOfRoomSaysSoUntilTheMomentPasses() {
        recorder = TestVoice.recorder(TestVoice.evidence(60), TestVoice.share(2L * Slab.BYTES), directory, clock);
        long t = TestVoice.START_MS;
        UUID first = TestVoice.uuid(70);
        recorder.noticed(first, TestVoice.name(first), TestVoice.START_MS);
        TestVoice.speak(recorder, first, t, t + 20, VoicePacketFlags.NONE);
        assertFalse(recorder.ranOutOfRoomSince(Long.MIN_VALUE + 1));

        for (int i = 0; i < 4; i++) {
            UUID uuid = TestVoice.uuid(71 + i);
            recorder.noticed(uuid, TestVoice.name(uuid), TestVoice.START_MS);
            clock.set(t + 100 + i);
            TestVoice.speak(recorder, uuid, t + 100 + i, t + 120 + i, VoicePacketFlags.NONE);
        }

        assertTrue(recorder.ranOutOfRoomSince(t + 100));
        assertFalse(recorder.ranOutOfRoomSince(t + 10_000));
    }

    @Test
    void encryptedPacketsAreDecryptedOnlyWhenTheClipIsComposed() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        AtomicLong decrypted = new AtomicLong();
        recorder.decryptor((data, offset, length) -> {
            decrypted.incrementAndGet();
            byte[] plain = new byte[length];
            for (int i = 0; i < length; i++) plain[i] = (byte) (data[offset + i] ^ 0x5A);
            return plain;
        });
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        for (long at = t; at < t + 1_000; at += 20) {
            byte[] packet = TestVoice.packet((int) at, 60);
            for (int i = 0; i < packet.length; i++) packet[i] ^= 0x5A;
            recorder.onPacket(TARGET, packet, 0, packet.length, VoicePacketFlags.ENCRYPTED, at);
        }
        assertEquals(0, decrypted.get());

        VoiceClipManifest manifest = recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 2_000, 10).build()).get().getClip().getManifest();

        assertEquals(2 * 50, decrypted.get());
        assertEquals(50, manifest.getTracks(0).getPacketCount());
    }

    @Test
    void aStereoPacketFromAMonoSpeakerIsCountedInvalidAndTheClipStillPassesTheUploadCheck() throws Exception {
        recorder = TestVoice.recorder(TestVoice.evidence(120), TestVoice.share(32 * TestVoice.MIB), directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        for (long at = t; at < t + 1_000; at += 20) {
            byte[] packet = TestVoice.packet((int) at, 60);
            if (at == t + 500) packet[0] = (byte) 0xFC;
            recorder.onPacket(TARGET, packet, 0, packet.length, VoicePacketFlags.NONE, at);
        }

        VoiceCapture capture = recorder.capture(TestVoice.spec(TARGET, CaptureView.TARGET_ONLY, t + 2_000, 10).build()).get(10, TimeUnit.SECONDS);

        CapturedVoiceClip clip = capture.getClip();
        assertNotNull(clip, String.valueOf(capture.getRefusal()));
        assertEquals(1, clip.getManifest().getTracksCount());
        assertEquals(49, clip.getManifest().getTracks(0).getPacketCount());
        VoiceClipScan.scan(Files.readAllBytes(clip.getFile()));
    }

    @Test
    void maintenanceDuringACaptureKeepsEveryRingWhileTheReservationFits() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        EvidenceShare share = TestVoice.share(64L * Slab.BYTES);
        recorder = new VoiceRecorder(TestVoice.evidence(120), share, blocking(entered, release), Logger.getAnonymousLogger(), clock::get);
        long t = TestVoice.START_MS;
        List<UUID> speakers = speakFor(recorder, 5, t, t + 60_000);

        CompletableFuture<VoiceCapture> capture = recorder.capture(TestVoice.spec(speakers.get(0), CaptureView.TARGET_ONLY, t + 60_000, 60).build());
        assertTrue(entered.await(10, TimeUnit.SECONDS));
        recorder.maintain(t + 60_000);
        recorder.maintain(t + 61_000);

        for (UUID speaker : speakers) assertNotNull(recorder.speaker(speaker).ring());
        assertTrue(share.usedBytes() <= share.limitBytes());
        release.countDown();
        assertNotNull(capture.get(10, TimeUnit.SECONDS).getClip());
        assertEquals(0, share.reservedBytes());
    }

    @Test
    void aCaptureThatNeedsRoomTakesTheOldestSpeechOfOthersAndKeepsEveryoneBuffered() throws Exception {
        EvidenceShare share = TestVoice.share(32L * Slab.BYTES);
        recorder = TestVoice.recorder(TestVoice.evidence(300), share, directory, clock);
        long t = TestVoice.START_MS;
        List<UUID> speakers = speakFor(recorder, 5, t, t + 90_000);
        int held = recorder.speaker(speakers.get(0)).ring().slabCount();

        VoiceCapture capture = recorder.capture(TestVoice.spec(speakers.get(0), CaptureView.TARGET_ONLY, t + 90_000, 90).build()).get(10, TimeUnit.SECONDS);

        assertNotNull(capture.getClip(), String.valueOf(capture.getRefusal()));
        assertEquals(held, recorder.speaker(speakers.get(0)).ring().slabCount());
        for (UUID speaker : speakers) assertNotNull(recorder.speaker(speaker).ring());
        assertTrue(share.usedBytes() <= share.limitBytes());
    }

    @Test
    void maintenanceOfAFullShareTrimsTheLongestBuffersAndKeepsEverySpeaker() {
        EvidenceShare share = TestVoice.share(64L * Slab.BYTES);
        recorder = TestVoice.recorder(TestVoice.evidence(300), share, directory, clock);
        long t = TestVoice.START_MS;
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t, t + 4_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, TARGET, t, t + 4_000, REPORTER);
        List<UUID> crowd = speakFor(recorder, 16, t + 4_000, t + 124_000);
        for (UUID speaker : crowd) TestVoice.sample(recorder, speaker, t + 4_000, t + 124_000, REPORTER, TARGET);
        assertTrue(share.exceeded());

        recorder.maintain(t + 124_000);

        assertFalse(share.exceeded());
        assertEquals(17, recorder.bufferedSpeakers());
        assertTrue(recorder.offersCapture(REPORTER, TARGET, t + 124_000));
    }

    @Test
    void aReportInACrowdStillGetsItsClipWhenTheShareIsFull() throws Exception {
        EvidenceShare share = TestVoice.share(64L * Slab.BYTES);
        recorder = TestVoice.recorder(TestVoice.evidence(300), share, directory, clock);
        long t = TestVoice.START_MS;
        List<UUID> crowd = speakFor(recorder, 16, t, t + 120_000);
        for (UUID speaker : crowd) TestVoice.sample(recorder, speaker, t, t + 120_000, REPORTER, TARGET);
        recorder.noticed(TARGET, "Target", TestVoice.START_MS);
        TestVoice.speak(recorder, TARGET, t + 120_000, t + 124_000, VoicePacketFlags.NONE);
        TestVoice.sample(recorder, TARGET, t + 120_000, t + 124_000, REPORTER);
        assertTrue(recorder.ranOutOfRoomSince(Long.MIN_VALUE + 1));

        VoiceCapture capture = recorder.capture(TestVoice.spec(TARGET, CaptureView.REPORTER, t + 124_000, 60).reporter(REPORTER).build())
                .get(10, TimeUnit.SECONDS);

        assertNotNull(capture.getClip(), String.valueOf(capture.getRefusal()));
        assertEquals(TARGET.toString(), capture.getClip().getManifest().getTracks(0).getSpeakerUuid());
        assertTrue(capture.getClip().trackCount() < 9, "tracks " + capture.getClip().trackCount());
        assertTrue(share.usedBytes() <= share.limitBytes());
    }

    @Test
    void aCaptureThatCannotFitIsRefusedWithoutSheddingAnyone() throws Exception {
        EvidenceShare share = TestVoice.share(8L * Slab.BYTES);
        recorder = TestVoice.recorder(TestVoice.evidence(120), share, directory, clock);
        long t = TestVoice.START_MS;
        List<UUID> speakers = speakFor(recorder, 2, t, t + 1_000);

        VoiceCapture capture = recorder.capture(TestVoice.spec(speakers.get(0), CaptureView.TARGET_ONLY, t + 1_000, 10).build()).get(10, TimeUnit.SECONDS);

        assertEquals(VoiceCapture.Refusal.MEMORY_BUDGET, capture.getRefusal());
        for (UUID speaker : speakers) assertNotNull(recorder.speaker(speaker).ring());
        assertEquals(0, share.reservedBytes());
    }

    private static List<UUID> speakFor(VoiceRecorder recorder, int count, long fromMs, long toMs) {
        List<UUID> speakers = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            UUID speaker = TestVoice.uuid(30 + i);
            recorder.noticed(speaker, TestVoice.name(speaker), TestVoice.START_MS);
            speakers.add(speaker);
        }
        for (UUID speaker : speakers) TestVoice.speak(recorder, speaker, fromMs, toMs, VoicePacketFlags.NONE);
        return speakers;
    }

    private VoiceOutput blocking(CountDownLatch entered, CountDownLatch release) {
        return new VoiceOutput() {
            @Override
            public Path directory() {
                return directory;
            }

            @Override
            public OutputStream create(Path file) throws IOException {
                entered.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return Files.newOutputStream(file);
            }
        };
    }
}
