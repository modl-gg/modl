package gg.modl.minecraft.features.voice.evidence;

import gg.modl.evidence.budget.EvidenceKind;
import gg.modl.evidence.budget.EvidenceMemoryBudget;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.VoicePlayers;
import gg.modl.minecraft.core.voice.VoiceProcessingNotice;
import gg.modl.minecraft.core.voice.VoiceTexts;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.minecraft.features.media.LocalMediaFiles;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceCaptureView;
import gg.modl.proto.modl.v1.VoiceClipUploadRequest;
import gg.modl.proto.modl.v1.VoiceContextPolicy;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceSettings;
import gg.modl.voice.recording.CaptureView;
import gg.modl.voice.recording.VoicePacketFlags;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceEvidenceTest {
    private static final long START_MS = 1_750_000_000_000L;
    private static final UUID TARGET = new UUID(0L, 1L);
    private static final UUID REPORTER = new UUID(0L, 2L);
    private static final UUID BYSTANDER = new UUID(0L, 3L);
    private static final VoicePlugin PLUGIN = VoicePlugin.newBuilder()
            .setKind(VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT).setVersion("2.6.27").build();

    @TempDir
    Path dataFolder;
    private final AtomicLong clock = new AtomicLong(START_MS);
    private final List<VoiceClipUploadRequest> uploads = new ArrayList<>();
    private VoiceProcessingNotice notice;
    private VoiceEvidence evidence;

    @BeforeEach
    void start() {
        notice = new VoiceProcessingNotice(new ImmediatePlayers(), new PlainTexts());
        evidence = VoiceEvidence.builder()
                .notice(notice)
                .names(uuid -> "Player" + uuid.getLeastSignificantBits())
                .share(EvidenceMemoryBudget.unclamped().share(EvidenceKind.VOICE, 0L))
                .files(LocalMediaFiles.voiceIn(dataFolder))
                .sender(this::upload)
                .serverName(() -> "lobby")
                .minecraftVersion("1.21.11")
                .voicePlugin(() -> PLUGIN)
                .decryptor(() -> null)
                .logger(PluginLogger.fromJul(Logger.getLogger("modl-test")))
                .clock(clock::get)
                .build();
        evidence.open();
        evidence.apply(VoiceSettings.newBuilder().setEvidenceEnabled(true).setBufferEveryone(true)
                .setWindowSeconds(120).setClipSeconds(60).setMemoryShareMb(16)
                .setContextSpeakers(VoiceContextPolicy.VOICE_CONTEXT_POLICY_TARGET_AND_CONVERSATION).build());
    }

    @AfterEach
    void stop() {
        evidence.close();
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
    void aLiveFlagCapturesOnlyTheTarget() {
        VoiceCaptureOrder flag = VoiceCaptureOrder.builder().target(TARGET).targetName("Target")
                .reason(VoiceCaptureReason.VOICE_CAPTURE_REASON_LIVE_FLAG)
                .view(VoiceCaptureView.VOICE_CAPTURE_VIEW_CONVERSATION).untilMs(START_MS).build();

        assertEquals(CaptureView.TARGET_ONLY, VoiceEvidence.viewOf(flag, VoiceEvidenceSettings.of(VoiceSettings.newBuilder()
                .setEvidenceEnabled(true)
                .setContextSpeakers(VoiceContextPolicy.VOICE_CONTEXT_POLICY_TARGET_AND_CONVERSATION).build())));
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

    private CompletableFuture<String> upload(File clip, VoiceClipUploadRequest request) {
        uploads.add(request);
        return CompletableFuture.completedFuture("clip-" + uploads.size());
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

    private static final class ImmediatePlayers implements VoicePlayers {
        @Override
        public void runForPlayer(UUID player, Runnable task) {
            task.run();
        }

        @Override
        public void sendActionBar(UUID player, ChatText text) {
        }

        @Override
        public void sendMessage(UUID player, ChatText text) {
        }
    }

    private static final class PlainTexts implements VoiceTexts {
        @Override
        public ChatText mutedNotice(long remainingMillis) {
            return ChatText.literal("muted");
        }

        @Override
        public ChatText processingNotice() {
            return ChatText.literal("processing");
        }
    }
}
