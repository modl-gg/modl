package gg.modl.voice.recording;

import gg.modl.evidence.budget.EvidenceKind;
import gg.modl.evidence.budget.EvidenceMemoryBudget;
import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

final class TestVoice {
    static final long MIB = 1024L * 1024;
    static final long START_MS = 1_750_000_000_000L;

    private TestVoice() {
    }

    static EvidenceShare share(long bytes) {
        return EvidenceMemoryBudget.unclamped().share(EvidenceKind.VOICE, bytes);
    }

    static VoicePolicy evidence(int windowSeconds) {
        return VoicePolicy.builder().evidenceEnabled(true).bufferEveryone(true).windowSeconds(windowSeconds).build();
    }

    static VoiceRecorder recorder(VoicePolicy policy, EvidenceShare share, Path directory, AtomicLong clock) {
        return new VoiceRecorder(policy, share, output(directory), Logger.getAnonymousLogger(), clock::get);
    }

    static VoiceOutput output(Path directory) {
        return new VoiceOutput() {
            @Override
            public Path directory() {
                return directory;
            }

            @Override
            public OutputStream create(Path file) throws IOException {
                return Files.newOutputStream(file);
            }
        };
    }

    static byte[] packet(int seed, int length) {
        byte[] packet = new byte[length];
        packet[0] = (byte) 0xF8;
        for (int i = 1; i < length; i++) packet[i] = (byte) (seed * 31 + i * 7 + 1);
        return packet;
    }

    static void speak(VoiceRecorder recorder, UUID speaker, long fromMs, long toMs, int flags) {
        for (long at = fromMs; at < toMs; at += 20) {
            byte[] packet = packet((int) (at / 20), 60);
            recorder.onPacket(speaker, packet, 0, packet.length, flags, at);
        }
    }

    static void sample(VoiceRecorder recorder, UUID speaker, long fromMs, long toMs, UUID... listeners) {
        for (long at = fromMs; at < toMs; at += 1_000) recorder.onAudienceSample(speaker, at, listeners, listeners.length);
    }

    static CaptureSpec.CaptureSpecBuilder spec(UUID target, CaptureView view, long untilMs, int seconds) {
        return CaptureSpec.builder()
                .target(target)
                .view(view)
                .seconds(seconds)
                .untilMs(untilMs)
                .reason(VoiceCaptureReason.VOICE_CAPTURE_REASON_REPORT)
                .serverName("survival")
                .mcVersion("1.21.11")
                .voicePlugin(VoicePlugin.newBuilder().setKind(VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT).setVersion("2.6.27").build())
                .maxContextSpeakers(8);
    }

    static String name(UUID uuid) {
        return "Player_" + (uuid.getLeastSignificantBits() & 0xFF);
    }

    static UUID uuid(int n) {
        return new UUID(0x0000_0000_0000_4000L, 0x8000_0000_0000_0000L | n);
    }
}
