package gg.modl.voice.recording;

import gg.modl.voice.format.VoicePacketFlags;
import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.Collections;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZeroAllocationTest {
    private static final int WARMUP_PACKETS = 50_000;
    private static final int MEASURED_PACKETS = 20_000;

    @TempDir
    Path directory;

    @Test
    void theMicrophonePathAllocatesNothingPerPacketAfterWarmup() {
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(threads.isThreadAllocatedMemorySupported());
        threads.setThreadAllocatedMemoryEnabled(true);
        VoiceRecorder recorder = new VoiceRecorder(TestVoice.evidence(30), TestVoice.share(64 * TestVoice.MIB), TestVoice.output(directory),
                Logger.getAnonymousLogger(), () -> 0L);
        UUID speaker = TestVoice.uuid(1);
        UUID muted = TestVoice.uuid(2);
        UUID exempt = TestVoice.uuid(3);
        UUID unnoticed = TestVoice.uuid(4);
        recorder.noticed(speaker, "Speaker");
        recorder.noticed(muted, "Muted");
        recorder.noticed(exempt, "Exempt");
        recorder.exempt(exempt, true);
        recorder.watched(Collections.singleton(speaker));
        byte[][] packets = new byte[64][];
        for (int i = 0; i < packets.length; i++) packets[i] = TestVoice.packet(i, 40 + i * 7);
        long[] clock = {TestVoice.START_MS};

        run(recorder, packets, clock, WARMUP_PACKETS, speaker, muted, exempt, unnoticed);
        long before = threads.getCurrentThreadAllocatedBytes();
        run(recorder, packets, clock, MEASURED_PACKETS, speaker, muted, exempt, unnoticed);
        long allocated = threads.getCurrentThreadAllocatedBytes() - before;

        assertTrue(allocated < MEASURED_PACKETS, "allocated " + allocated + " bytes over " + MEASURED_PACKETS + " packets");
        assertEquals(1, recorder.bufferedSpeakers());
        recorder.close();
    }

    private static void run(VoiceRecorder recorder, byte[][] packets, long[] clock, int count, UUID speaker, UUID muted, UUID exempt, UUID unnoticed) {
        for (int i = 0; i < count; i++) {
            byte[] packet = packets[i & (packets.length - 1)];
            long now = clock[0] += 20;
            recorder.onPacket(speaker, packet, 0, packet.length, (i & 7) == 0 ? VoicePacketFlags.WHISPER : VoicePacketFlags.NONE, now);
            recorder.onPacket(muted, packet, 0, packet.length, VoicePacketFlags.MUTED, now);
            recorder.onPacket(exempt, packet, 0, packet.length, VoicePacketFlags.NONE, now);
            recorder.onPacket(unnoticed, packet, 0, packet.length, VoicePacketFlags.NONE, now);
        }
    }
}
