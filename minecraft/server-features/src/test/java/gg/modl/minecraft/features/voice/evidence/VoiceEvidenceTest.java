package gg.modl.minecraft.features.voice.evidence;

import gg.modl.evidence.budget.EvidenceKind;
import gg.modl.evidence.budget.EvidenceMemoryBudget;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.VoiceProcessingNotice;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.minecraft.features.media.LocalMediaFiles;
import gg.modl.proto.fixtures.NetworkEnvelopeFixtures;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceCaptureView;
import gg.modl.proto.modl.v1.VoiceClipUploadRequest;
import gg.modl.proto.modl.v1.VoiceContextPolicy;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceSettings;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoicePacketFlags;
import gg.modl.voice.recording.CaptureView;
import gg.modl.voice.recording.DisruptiveEpisode;
import gg.modl.voice.recording.MicActivityMeter;
import gg.modl.voice.recording.VoiceSegment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceEvidenceTest {
    private static final long START_MS = 1_750_000_000_000L;
    private static final UUID TARGET = new UUID(0L, 1L);
    private static final UUID REPORTER = new UUID(0L, 2L);
    private static final UUID BYSTANDER = new UUID(0L, 3L);
    private static final UUID UNNOTICED = new UUID(0L, 4L);
    private static final UUID EXEMPT = new UUID(0L, 5L);
    private static final VoicePlugin PLUGIN = VoicePlugin.newBuilder()
            .setKind(VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT).setVersion("2.6.27").build();

    @TempDir
    Path dataFolder;
    private final AtomicLong clock = new AtomicLong(START_MS);
    private final List<VoiceClipUploadRequest> uploads = new CopyOnWriteArrayList<>();
    private final List<CompletableFuture<String>> heldUploads = new CopyOnWriteArrayList<>();
    private final List<Runnable> heldGrants = new CopyOnWriteArrayList<>();
    private volatile boolean holdUploads;
    private volatile Runnable beforeNaming = () -> {
    };
    private volatile VoicePlugin capturingPlugin = PLUGIN;
    private VoiceProcessingNotice notice;
    private VoiceEvidence evidence;
    private final Set<UUID> staffTargets = ConcurrentHashMap.newKeySet();
    private final MicActivityMeter meter = new MicActivityMeter();

    @BeforeEach
    void start() {
        notice = new VoiceProcessingNotice(new ImmediateVoicePlayers(), new PlainVoiceTexts());
        evidence = VoiceEvidence.builder()
                .notice(notice)
                .names(uuid -> {
                    beforeNaming.run();
                    return "Player" + uuid.getLeastSignificantBits();
                })
                .staffTargeted(staffTargets::contains)
                .share(EvidenceMemoryBudget.unclamped().share(EvidenceKind.VOICE, 0L))
                .files(LocalMediaFiles.voiceIn(dataFolder))
                .sender(this::upload)
                .serverName(() -> "lobby")
                .minecraftVersion("1.21.11")
                .voicePlugin(() -> capturingPlugin)
                .decryptor(() -> null)
                .meter(meter)
                .logger(PluginLogger.fromJul(Logger.getLogger("modl-test")))
                .clock(clock::get)
                .build();
        evidence.open();
        for (UUID player : new UUID[]{TARGET, REPORTER, BYSTANDER}) evidence.playerJoined(player);
        buffering(true);
    }

    @AfterEach
    void stop() {
        evidence.close();
    }

    @Test
    void aMemberAnswersTheHubWithTheSharedVoiceBytes() {
        MemberVoiceCapture member = new MemberVoiceCapture(() -> evidence, PluginLogger.fromJul(Logger.getLogger("modl-test")), clock::get);
        VoiceCaptureRequest request = NetworkEnvelopeFixtures.MEMBER_VOICE_CAPTURE_REQUEST.envelope().getVoiceCaptureRequest();

        assertArrayEquals(NetworkEnvelopeFixtures.MEMBER_VOICE_CAPTURE_RESULT.bytes(), RealtimeEnvelope.newBuilder()
                .setVoiceCaptureResult(MemberVoiceCapture.resultOf(request, VoiceClipOutcome.captured(NetworkEnvelopeFixtures.VOICE_CLIP_ID)))
                .build().toByteArray());
        assertEquals(VoiceBufferState.NOT_BUFFERED,
                member.bufferState(NetworkEnvelopeFixtures.MEMBER_VOICE_BUFFER_QUERY.envelope().getVoiceBufferQuery()));
    }

    @Test
    void aSpeakerIsNamedByTheNameTheyWereBufferedUnder() {
        known(TARGET);
        speak(TARGET, 0, 2_000);

        assertEquals("Player1", evidence.nameOf(TARGET));
    }

    @Test
    void nobodyIsBufferedBeforeTheProcessingNoticeReachedThem() {
        evidence.exempt(TARGET, false);
        speak(TARGET, 0, 2_000);

        assertFalse(evidence.admittedSpeakers().contains(TARGET));
        assertEquals(VoiceBufferState.NOT_BUFFERED, evidence.bufferState(TARGET));

        notice.setActive(true);
        notice.connected(TARGET);
        speak(TARGET, 2_000, 4_000);

        assertTrue(evidence.admittedSpeakers().contains(TARGET));
        assertEquals(VoiceBufferState.BUFFERED, evidence.bufferState(TARGET));
    }

    @Test
    void anExemptPlayerOrOneWhoseExemptionIsUnknownIsNeverBuffered() {
        noticed(TARGET, BYSTANDER);
        evidence.exempt(TARGET, true);
        speak(TARGET, 0, 2_000);
        speak(BYSTANDER, 0, 2_000);

        assertFalse(evidence.admittedSpeakers().contains(TARGET));
        assertFalse(evidence.admittedSpeakers().contains(BYSTANDER));
        assertEquals(VoiceBufferState.EXEMPT, evidence.bufferState(TARGET));
        assertEquals(VoiceBufferState.NOT_BUFFERED, evidence.bufferState(BYSTANDER));
    }

    @Test
    void anExemptionLiftedWhileThePlayerWasAwayLetsThemBeBufferedWhenTheyReturn() {
        noticed(TARGET);
        evidence.exempt(TARGET, true);
        evidence.playerLeft(TARGET);

        evidence.playerJoined(TARGET);
        evidence.exempt(TARGET, false);
        speak(TARGET, 0, 2_000);

        assertEquals(VoiceBufferState.BUFFERED, evidence.bufferState(TARGET));
    }

    @Test
    void anExemptionAnswerForAPlayerWhoAlreadyLeftIsIgnored() {
        noticed(TARGET);
        evidence.playerLeft(TARGET);
        evidence.exempt(TARGET, true);

        evidence.playerJoined(TARGET);
        assertEquals(VoiceBufferState.NOT_BUFFERED, evidence.bufferState(TARGET));
        speak(TARGET, 0, 2_000);
        assertFalse(evidence.admittedSpeakers().contains(TARGET));
    }

    @Test
    void aPlayerWhoQuitsWhileTheirVoiceIsBeingAdmittedIsDecidedAgainWhenTheyReturn() throws Exception {
        known(TARGET);
        Thread quit = new Thread(() -> evidence.playerLeft(TARGET));
        beforeNaming = () -> {
            beforeNaming = () -> {
            };
            quit.start();
            joinBriefly(quit);
        };
        speak(TARGET, 0, 20);
        quit.join(TimeUnit.SECONDS.toMillis(10));
        assertFalse(quit.isAlive());

        evidence.playerJoined(TARGET);
        speak(TARGET, 20, 2_000);
        assertFalse(evidence.admittedSpeakers().contains(TARGET));

        evidence.exempt(TARGET, false);
        speak(TARGET, 2_000, 4_000);
        assertTrue(evidence.admittedSpeakers().contains(TARGET));
    }

    @Test
    void whileNoVoicePluginCanCaptureNothingIsBufferedOrOffered() throws Exception {
        known(TARGET, REPORTER);
        capturingPlugin = null;
        evidence.voicePluginChanged();
        speak(TARGET, 1_000, 5_000, REPORTER);

        assertFalse(evidence.active());
        assertFalse(evidence.wantsAudience(TARGET));
        assertTrue(evidence.admittedSpeakers().isEmpty());
        assertFalse(evidence.offersCapture(REPORTER, TARGET));
        assertEquals(VoiceBufferState.OFF, evidence.bufferState(TARGET));
        assertEquals(0, evidence.memoryShareMb());
        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_VOICE_PLUGIN, report().get(10, TimeUnit.SECONDS).getOutcome());

        capturingPlugin = PLUGIN;
        evidence.voicePluginChanged();
        known(TARGET, REPORTER);
        speak(TARGET, 5_000, 9_000, REPORTER);

        assertTrue(evidence.offersCapture(REPORTER, TARGET));
        assertEquals(VoiceBufferState.BUFFERED, evidence.bufferState(TARGET));
        assertEquals(16, evidence.memoryShareMb());
    }

    @Test
    void nobodyIsBufferedOnAnExemptionAnswerFromBeforeTheSwitchBackOn() {
        known(TARGET);
        speak(TARGET, 0, 2_000);
        long before = evidence.listeningPeriod();
        evidence.apply(VoiceSettings.newBuilder().setEvidenceEnabled(false).build());
        assertEquals(VoiceExemptions.NOT_LISTENING, evidence.listeningPeriod());

        buffering(true);
        assertNotEquals(before, evidence.listeningPeriod());
        assertFalse(evidence.wantsAudience(TARGET));
        evidence.exempt(TARGET, true);
        speak(TARGET, 2_000, 4_000);
        assertEquals(VoiceBufferState.EXEMPT, evidence.bufferState(TARGET));

        evidence.exempt(TARGET, false);
        speak(TARGET, 4_000, 6_000);
        assertEquals(VoiceBufferState.BUFFERED, evidence.bufferState(TARGET));
    }

    @Test
    void changingTheSettingsWhileListeningKeepsTheExemptionAnswers() {
        known(TARGET);
        long before = evidence.listeningPeriod();

        evidence.listenLive(true);
        buffering(false);

        assertEquals(before, evidence.listeningPeriod());
        assertTrue(evidence.wantsAudience(TARGET));
    }

    @Test
    void reportsOfPlayersWhoAreNotHereDoNotCrowdOutThoseWhoAre() {
        buffering(false);
        known(TARGET);
        for (int index = 0; index <= 4_096; index++) {
            evidence.raiseBuffering(new UUID(5L, index), VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED);
        }

        evidence.raiseBuffering(TARGET, VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED);
        speak(TARGET, 0, 2_000);

        assertEquals(Collections.singleton(TARGET), evidence.reportedPlayers());
        assertEquals(VoiceBufferState.BUFFERED, evidence.bufferState(TARGET));
    }

    @Test
    void aReportAttachesAClipWithWhatTheReporterHeard() throws Exception {
        known(TARGET, REPORTER);
        speak(TARGET, 1_000, 5_000, REPORTER);
        clock.set(START_MS + 10_000);

        assertTrue(evidence.offersCapture(REPORTER, TARGET));
        VoiceClipOutcome outcome = report().get(10, TimeUnit.SECONDS);

        assertEquals("clip-1", outcome.getClipId());
        assertEquals(TARGET.toString(), uploads.get(0).getTargetUuid());
        assertEquals(VoiceCaptureReason.VOICE_CAPTURE_REASON_REPORT, uploads.get(0).getReason());
    }

    @Test
    void aReporterWhoHeardNothingIsOfferedNoVoice() throws Exception {
        known(TARGET, REPORTER);
        speak(TARGET, 1_000, 5_000, BYSTANDER);
        clock.set(START_MS + 10_000);

        assertFalse(evidence.offersCapture(REPORTER, TARGET));
        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_HEARD, report().get(10, TimeUnit.SECONDS).getOutcome());
        assertTrue(uploads.isEmpty());
    }

    @Test
    void aTargetWhoQuitIsStillCaptured() throws Exception {
        known(TARGET, REPORTER);
        speak(TARGET, 1_000, 5_000, REPORTER);
        evidence.playerLeft(TARGET);
        clock.set(START_MS + 10_000);

        assertEquals("clip-1", report().get(10, TimeUnit.SECONDS).getClipId());
    }

    @Test
    void aSecondReportOfTheSameSpeechReusesTheClip() throws Exception {
        known(TARGET, REPORTER);
        speak(TARGET, 1_000, 5_000, REPORTER);
        clock.set(START_MS + 10_000);

        String first = report().get(10, TimeUnit.SECONDS).getClipId();
        clock.set(START_MS + 15_000);
        String second = report().get(10, TimeUnit.SECONDS).getClipId();

        assertEquals(first, second);
        assertEquals(1, uploads.size());
    }

    @Test
    void speechFromBeforeTheClipLengthIsOfferedAndCaptured() throws Exception {
        known(TARGET, REPORTER);
        speak(TARGET, 1_000, 5_000, REPORTER);
        clock.set(START_MS + 100_000);

        assertTrue(evidence.offersCapture(REPORTER, TARGET));
        assertEquals("clip-1", report().get(10, TimeUnit.SECONDS).getClipId());
        assertEquals("clip-1", report().get(10, TimeUnit.SECONDS).getClipId());
        assertEquals(1, uploads.size());
    }

    @Test
    void aClipEndsWithTheLastWordsOnlyWhenTheyBeganBeforeItsWindow() {
        List<TimeSpan> heard = Arrays.asList(new TimeSpan(1_000, 2_000), new TimeSpan(30_000, 45_000));

        assertEquals(45_000, VoiceEvidence.endOfLastHeard(heard, 100_000, 60_000));
        assertEquals(90_000, VoiceEvidence.endOfLastHeard(heard, 90_000, 60_000));
        assertEquals(40_000, VoiceEvidence.endOfLastHeard(heard, 40_000, 5_000));
        assertEquals(100_000, VoiceEvidence.endOfLastHeard(Collections.<TimeSpan>emptyList(), 100_000, 60_000));
    }

    @Test
    void anotherReporterOfTheSameSpeechGetsAClipOfTheirOwn() throws Exception {
        UUID secondReporter = new UUID(0L, 4L);
        known(TARGET, REPORTER, secondReporter, BYSTANDER);
        speak(TARGET, 1_000, 5_000, REPORTER, secondReporter);
        speak(BYSTANDER, 5_000, 7_000, REPORTER);
        clock.set(START_MS + 10_000);

        assertEquals("clip-1", report().get(10, TimeUnit.SECONDS).getClipId());
        assertEquals("clip-2", evidence.capture(VoiceCaptureOrder.report(secondReporter, TARGET, "Target", clock.get()), null)
                .get(10, TimeUnit.SECONDS).getClipId());
        assertEquals(2, uploads.get(0).getTrackCount());
        assertEquals(1, uploads.get(1).getTrackCount());
    }

    @Test
    void packetsAreWantedOnlyWhileTheSpeakerIsRecordedOrHeardLive() {
        known(TARGET);
        assertTrue(evidence.wantsPackets(TARGET));

        buffering(false);
        assertFalse(evidence.wantsPackets(TARGET));
        evidence.listenLive(true);
        assertTrue(evidence.wantsPackets(TARGET));
        evidence.exempt(TARGET, true);
        assertFalse(evidence.wantsPackets(TARGET));
        evidence.exempt(TARGET, false);
        evidence.listenLive(false);
        evidenceOff();
        assertFalse(evidence.wantsPackets(TARGET));
    }

    @Test
    void twoReportsOfTheSameSpeechWhileTheFirstIsStillUploadingShareOneClip() throws Exception {
        known(TARGET, REPORTER);
        speak(TARGET, 1_000, 5_000, REPORTER);
        clock.set(START_MS + 10_000);
        holdUploads = true;

        CompletableFuture<VoiceClipOutcome> first = report();
        CompletableFuture<VoiceClipOutcome> second = report();
        awaitUploads(1);
        heldGrants.get(0).run();

        assertEquals("clip-1", first.get(10, TimeUnit.SECONDS).getClipId());
        assertEquals("clip-1", second.get(10, TimeUnit.SECONDS).getClipId());
        assertEquals(1, uploads.size());
        heldUploads.get(0).complete("clip-1");
    }

    @Test
    void aClipIsReportedOnceGrantedAndAFailedUploadIsNotReused() throws Exception {
        known(TARGET, REPORTER);
        speak(TARGET, 1_000, 5_000, REPORTER);
        clock.set(START_MS + 10_000);
        holdUploads = true;

        CompletableFuture<VoiceClipOutcome> first = report();
        awaitUploads(1);
        heldGrants.get(0).run();
        assertEquals("clip-1", first.get(10, TimeUnit.SECONDS).getClipId());
        heldUploads.get(0).completeExceptionally(new IllegalStateException("confirm failed"));

        holdUploads = false;
        clock.set(START_MS + 11_000);
        assertEquals("clip-2", report().get(10, TimeUnit.SECONDS).getClipId());
    }

    @Test
    void withoutBufferingEveryoneOnlyReportedAndStaffTargetedPlayersAreBuffered() {
        buffering(false);
        known(TARGET, REPORTER, BYSTANDER);
        speak(TARGET, 0, 2_000, REPORTER);
        speak(BYSTANDER, 0, 2_000, REPORTER);
        assertEquals(VoiceBufferState.NOT_BUFFERED, evidence.bufferState(TARGET));
        assertEquals(VoiceBufferState.NOT_BUFFERED, evidence.bufferState(BYSTANDER));

        evidence.raiseBuffering(TARGET, VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED);
        staffTargets.add(BYSTANDER);
        evidence.staffTargetChanged(BYSTANDER);
        speak(TARGET, 2_000, 4_000, REPORTER);
        speak(BYSTANDER, 2_000, 4_000, REPORTER);

        assertEquals(VoiceBufferState.BUFFERED, evidence.bufferState(TARGET));
        assertEquals(VoiceBufferState.BUFFERED, evidence.bufferState(BYSTANDER));
        assertEquals(VoiceBufferState.NOT_BUFFERED, evidence.bufferState(REPORTER));
    }

    @Test
    void aWatchedPlayerIsBufferedWithoutBufferingEveryone() {
        buffering(false);
        known(TARGET, REPORTER, BYSTANDER);
        speak(TARGET, 0, 1_000, REPORTER);

        evidence.watch(Collections.singleton(TARGET), false);
        speak(TARGET, 1_000, 2_000, REPORTER);
        speak(BYSTANDER, 1_000, 2_000, REPORTER);

        assertEquals(VoiceBufferState.BUFFERED, evidence.bufferState(TARGET));
        assertEquals(VoiceBufferState.NOT_BUFFERED, evidence.bufferState(BYSTANDER));
    }

    @Test
    void withEvidenceOffOnlyWatchedNoticedPlayersWithoutAnExemptionGiveSegments() throws Exception {
        evidenceOff();
        evidence.listenLive(true);
        evidence.watch(new HashSet<>(Arrays.asList(TARGET, REPORTER, UNNOTICED)), false);
        known(TARGET, BYSTANDER);
        noticed(REPORTER);
        evidence.exempt(REPORTER, true);
        evidence.playerJoined(UNNOTICED);
        evidence.exempt(UNNOTICED, false);

        for (UUID speaker : new UUID[]{TARGET, REPORTER, BYSTANDER, UNNOTICED}) speak(speaker, 0, 11_000);
        clock.set(START_MS + 13_000);
        List<VoiceSegment> segments = evidence.segments();

        assertEquals(1, segments.size());
        assertEquals(TARGET, segments.get(0).speaker());
        assertEquals(START_MS, segments.get(0).startedAtMs());
        for (VoiceSegment segment : segments) segment.close();
        assertTrue(evidence.liveActive());
        assertFalse(evidence.active());
        assertEquals(VoiceBufferState.OFF, evidence.bufferState(TARGET));
        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_DISABLED, report().get(10, TimeUnit.SECONDS).getOutcome());
        assertTrue(uploads.isEmpty());
    }

    @Test
    void watchingEveryoneGivesSegmentsOfEveryAdmittedSpeaker() {
        evidenceOff();
        evidence.listenLive(true);
        known(TARGET, BYSTANDER);
        speak(TARGET, 0, 20);
        speak(BYSTANDER, 0, 20);
        evidence.watch(Collections.<UUID>emptySet(), true);

        speak(TARGET, 1_000, 12_000);
        speak(BYSTANDER, 1_000, 12_000);
        clock.set(START_MS + 14_000);
        List<VoiceSegment> segments = evidence.segments();

        Set<UUID> speakers = new HashSet<>();
        for (VoiceSegment segment : segments) {
            speakers.add(segment.speaker());
            segment.close();
        }
        assertEquals(new HashSet<>(Arrays.asList(TARGET, BYSTANDER)), speakers);
    }

    @Test
    void whileEveryoneIsWatchedTheFirstWordsAfterTheNoticeAreSent() {
        evidenceOff();
        evidence.listenLive(true);
        evidence.watch(Collections.<UUID>emptySet(), true);
        evidence.exempt(TARGET, false);
        speak(TARGET, 0, 3_000);

        noticed(TARGET);
        speak(TARGET, 3_000, 14_000);
        clock.set(START_MS + 16_000);
        List<VoiceSegment> segments = evidence.segments();

        assertEquals(1, segments.size());
        assertEquals(START_MS + 3_000, segments.get(0).startedAtMs());
        for (VoiceSegment segment : segments) segment.close();
    }

    @Test
    void theLastWordsOfAWatchedPlayerWhoQuitAreSent() {
        assertLastWordsAreSent(Collections.singleton(TARGET), false);
    }

    @Test
    void theLastWordsOfAPlayerWhoQuitAreSentWhileEveryoneIsWatched() {
        assertLastWordsAreSent(Collections.<UUID>emptySet(), true);
    }

    @Test
    void theLastWordsAreForgottenWhenLiveVoiceIsSwitchedOff() {
        evidenceOff();
        evidence.listenLive(true);
        evidence.watch(Collections.singleton(TARGET), false);
        known(TARGET);
        speak(TARGET, 0, 4_000);
        evidence.playerLeft(TARGET);

        evidence.listenLive(false);
        evidence.listenLive(true);

        assertTrue(evidence.segments().isEmpty());
    }

    private void assertLastWordsAreSent(Set<UUID> watched, boolean everyone) {
        evidenceOff();
        evidence.listenLive(true);
        evidence.watch(watched, everyone);
        known(TARGET);
        speak(TARGET, 0, 4_000);
        evidence.playerLeft(TARGET);
        evidence.watch(Collections.<UUID>emptySet(), everyone);

        List<VoiceSegment> segments = evidence.segments();

        assertEquals(1, segments.size());
        assertEquals(TARGET, segments.get(0).speaker());
        assertEquals(START_MS, segments.get(0).startedAtMs());
        for (VoiceSegment segment : segments) segment.close();
        assertTrue(evidence.segments().isEmpty());
    }

    @Test
    void nothingIsListenedToWhileLiveVoiceAndEvidenceAreOff() {
        evidenceOff();
        evidence.watch(Collections.singleton(TARGET), false);
        known(TARGET);
        speak(TARGET, 0, 70_000);

        assertTrue(evidence.segments().isEmpty());
        assertTrue(meter.drain(clock.get()).isEmpty());
        assertEquals(0, evidence.memoryShareMb());
    }

    @Test
    void theMeterCountsAnOpenMicrophoneButNeitherSpeechNorExemptPlayers() {
        evidenceOff();
        evidence.listenLive(true);
        known(TARGET, REPORTER);
        noticed(EXEMPT);
        evidence.playerJoined(EXEMPT);
        evidence.exempt(EXEMPT, true);
        for (long at = 0; at < 70_000; at += 20) {
            clock.set(START_MS + at);
            evidence.onPacket(TARGET, packet((int) (at / 20)), VoicePacketFlags.NONE);
            if ((at / 5_000) % 2 == 0) evidence.onPacket(REPORTER, packet((int) (at / 20)), VoicePacketFlags.NONE);
            evidence.onPacket(EXEMPT, packet((int) (at / 20)), VoicePacketFlags.NONE);
        }

        List<DisruptiveEpisode> episodes = meter.drain(clock.get());

        assertEquals(1, episodes.size());
        assertEquals(TARGET, episodes.get(0).getSpeaker());
    }

    @Test
    void aCaptureNamedByThePanelIsUploadedForThatServer() throws Exception {
        known(TARGET, REPORTER);
        speak(TARGET, 0, 5_000, REPORTER);
        VoiceCaptureOrder order = VoiceCaptureOrder.builder().target(TARGET).targetName("Target")
                .reason(VoiceCaptureReason.VOICE_CAPTURE_REASON_LIVE_FLAG).view(VoiceCaptureView.VOICE_CAPTURE_VIEW_CONVERSATION)
                .untilMs(clock.get()).serverName("Survival").build();

        evidence.capture(order, "request-1").get(10, TimeUnit.SECONDS);

        assertEquals(1, uploads.size());
        assertEquals("Survival", uploads.get(0).getServerName());
        assertEquals("request-1", uploads.get(0).getCaptureRequestId());
    }

    @Test
    void settingsMissingTheirLimitsAreTreatedAsNotReceived() throws Exception {
        evidence.apply(VoiceSettings.newBuilder().setEvidenceEnabled(true).setBufferEveryone(true).build());

        assertEquals(VoiceBufferState.OFF, evidence.bufferState(TARGET));
        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_DISABLED, report().get(10, TimeUnit.SECONDS).getOutcome());
    }

    @Test
    void aLiveFlagFollowsTheRequestedViewUnderTheConversationSetting() {
        VoiceCaptureOrder flag = VoiceCaptureOrder.builder().target(TARGET).targetName("Target")
                .reason(VoiceCaptureReason.VOICE_CAPTURE_REASON_LIVE_FLAG)
                .view(VoiceCaptureView.VOICE_CAPTURE_VIEW_CONVERSATION).untilMs(START_MS).build();

        assertEquals(CaptureView.CONVERSATION, VoiceEvidence.viewOf(flag, settingsWith(VoiceContextPolicy.VOICE_CONTEXT_POLICY_TARGET_AND_CONVERSATION)));
        assertEquals(CaptureView.TARGET_ONLY, VoiceEvidence.viewOf(flag, settingsWith(VoiceContextPolicy.VOICE_CONTEXT_POLICY_TARGET_ONLY)));
    }

    private static VoiceEvidenceSettings settingsWith(VoiceContextPolicy context) {
        return VoiceEvidenceSettings.of(VoiceSettings.newBuilder()
                .setEvidenceEnabled(true).setWindowSeconds(120).setClipSeconds(60).setMemoryShareMb(16).setMaxContextSpeakers(4)
                .setContextSpeakers(context).build());
    }

    @Test
    void withEvidenceOffNothingIsCaptured() throws Exception {
        evidence.apply(VoiceSettings.newBuilder().setEvidenceEnabled(false).build());

        assertEquals(VoiceBufferState.OFF, evidence.bufferState(TARGET));
        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_DISABLED, report().get(10, TimeUnit.SECONDS).getOutcome());
        assertEquals(0, evidence.memoryShareMb());
    }

    private CompletableFuture<VoiceClipOutcome> report() {
        return evidence.capture(VoiceCaptureOrder.report(REPORTER, TARGET, "Target", clock.get()), null);
    }

    private CompletableFuture<String> upload(File clip, VoiceClipUploadRequest request, Consumer<String> granted) {
        uploads.add(request);
        String clipId = "clip-" + uploads.size();
        if (holdUploads) {
            CompletableFuture<String> stored = new CompletableFuture<>();
            heldUploads.add(stored);
            heldGrants.add(() -> granted.accept(clipId));
            return stored;
        }
        granted.accept(clipId);
        return CompletableFuture.completedFuture(clipId);
    }

    private void buffering(boolean everyone) {
        evidence.apply(VoiceSettings.newBuilder().setEvidenceEnabled(true).setBufferEveryone(everyone)
                .setWindowSeconds(120).setClipSeconds(60).setMemoryShareMb(16).setMaxContextSpeakers(4)
                .setContextSpeakers(VoiceContextPolicy.VOICE_CONTEXT_POLICY_TARGET_AND_CONVERSATION).build());
    }

    private void evidenceOff() {
        evidence.apply(VoiceSettings.newBuilder().setEvidenceEnabled(false).setMemoryShareMb(16).build());
    }

    private void awaitUploads(int count) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (heldGrants.size() < count && System.nanoTime() < deadline) Thread.sleep(10);
        assertEquals(count, heldGrants.size());
    }

    private static void joinBriefly(Thread thread) {
        try {
            thread.join(200);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void noticed(UUID... players) {
        notice.setActive(true);
        for (UUID player : players) notice.connected(player);
    }

    private void known(UUID... players) {
        noticed(players);
        for (UUID player : players) evidence.exempt(player, false);
    }

    private void speak(UUID speaker, long fromOffset, long toOffset, UUID... listeners) {
        List<UUID> heard = new ArrayList<>();
        Collections.addAll(heard, listeners);
        for (long at = fromOffset; at < toOffset; at += 20) {
            clock.set(START_MS + at);
            evidence.onPacket(speaker, packet((int) (at / 20)), VoicePacketFlags.NONE);
            if (at % 1_000 == 0 && !heard.isEmpty()) evidence.onAudience(speaker, heard, heard.hashCode());
        }
    }

    private static byte[] packet(int seed) {
        byte[] packet = new byte[60];
        packet[0] = (byte) 0xF8;
        for (int i = 1; i < packet.length; i++) packet[i] = (byte) (seed * 31 + i * 7 + 1);
        return packet;
    }
}
