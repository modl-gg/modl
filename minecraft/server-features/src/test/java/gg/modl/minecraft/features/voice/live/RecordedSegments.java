package gg.modl.minecraft.features.voice.live;

import gg.modl.evidence.budget.EvidenceKind;
import gg.modl.evidence.budget.EvidenceMemoryBudget;
import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.voice.format.VoicePacketFlags;
import gg.modl.voice.recording.VoiceOutput;
import gg.modl.voice.recording.VoicePolicy;
import gg.modl.voice.recording.VoiceRecorder;
import gg.modl.voice.recording.VoiceSegment;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static java.util.Collections.singleton;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class RecordedSegments implements AutoCloseable {
    static final long START_MS = 1_750_000_000_000L;
    private static final long PACKET_MS = 20L;
    private static final long SPEECH_MS = 11_000L;
    private static final long PAUSE_MS = 2_000L;
    private static final long SHARE_BYTES = 32L * 1024L * 1024L;

    private final EvidenceShare share = EvidenceMemoryBudget.unclamped().share(EvidenceKind.VOICE, SHARE_BYTES);
    private final VoiceRecorder recorder = new VoiceRecorder(VoicePolicy.builder().windowSeconds(60).build(), share, new NoOutput(),
            Logger.getAnonymousLogger(), () -> START_MS);

    VoiceSegment spokenBy(UUID speaker) {
        recorder.noticed(speaker, "Speaker", START_MS);
        recorder.watched(singleton(speaker), false);
        for (long at = 0; at < SPEECH_MS; at += PACKET_MS) {
            byte[] packet = packet((int) (at / PACKET_MS));
            recorder.onPacket(speaker, packet, 0, packet.length, VoicePacketFlags.NONE, START_MS + at);
        }
        List<VoiceSegment> segments = recorder.segmenter().poll(START_MS + SPEECH_MS + PAUSE_MS);
        assertEquals(1, segments.size());
        return segments.get(0);
    }

    long reservedBytes() {
        return share.reservedBytes();
    }

    @Override
    public void close() {
        recorder.close();
    }

    private static byte[] packet(int seed) {
        byte[] packet = new byte[60];
        packet[0] = (byte) 0xF8;
        for (int i = 1; i < packet.length; i++) packet[i] = (byte) (seed * 31 + i * 7 + 1);
        return packet;
    }

    private static final class NoOutput implements VoiceOutput {
        @Override
        public Path directory() {
            throw new UnsupportedOperationException("A live segment is never written to a file");
        }

        @Override
        public OutputStream create(Path file) throws IOException {
            throw new IOException("A live segment is never written to a file");
        }
    }
}
