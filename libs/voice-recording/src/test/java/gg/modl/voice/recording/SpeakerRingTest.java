package gg.modl.voice.recording;

import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.voice.format.VoiceLimits;
import gg.modl.voice.format.VoicePacketFlags;
import org.junit.jupiter.api.Test;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpeakerRingTest {
    @Test
    void recordsOlderThanTheWindowAreEvictedAndSlabsGoBackToThePool() {
        EvidenceShare share = TestVoice.share(16L * Slab.BYTES);
        SlabPool pool = new SlabPool(share, 4);
        SpeakerRing ring = new SpeakerRing(pool, 30_000);
        for (long at = 0; at < 120_000; at += 20) ring.append(at, VoicePacketFlags.NONE, TestVoice.packet((int) at, 100), 0, 100);

        List<Long> arrivals = arrivals(ring);
        assertTrue(arrivals.get(0) >= 120_000 - 20 - 30_000);
        assertEquals(119_980L, arrivals.get(arrivals.size() - 1));
        assertTrue(ring.retainedBytes() <= (long) SpeakerRing.maxSlabs(30_000) * Slab.BYTES);
        ring.evict(Long.MAX_VALUE);
        assertTrue(ring.empty());
        assertEquals(0, ring.retainedBytes());
        assertTrue(share.usedBytes() <= 4L * Slab.BYTES);
    }

    @Test
    void theByteCapKeepsALoudSpeakerWithinItsSlabs() {
        EvidenceShare share = TestVoice.share(64L * Slab.BYTES);
        SpeakerRing ring = new SpeakerRing(new SlabPool(share, 4), 30_000);
        for (long at = 0; at < 30_000; at += 5) ring.append(at, VoicePacketFlags.NONE, TestVoice.packet((int) at, 1_000), 0, 1_000);

        assertEquals((long) SpeakerRing.maxSlabs(30_000) * Slab.BYTES, ring.retainedBytes());
        assertEquals(0, ring.droppedPackets());
    }

    @Test
    void aShedRingTakesNoMoreSlabs() {
        EvidenceShare share = TestVoice.share(4L * Slab.BYTES);
        SpeakerRing ring = new SpeakerRing(new SlabPool(share, 0), 30_000);
        ring.append(0, VoicePacketFlags.NONE, TestVoice.packet(1, 100), 0, 100);
        ring.releaseAll();

        assertEquals(SpeakerRing.Append.RELEASED, ring.append(20, VoicePacketFlags.NONE, TestVoice.packet(2, 100), 0, 100));
        assertEquals(0, share.usedBytes());
    }

    @Test
    void aPinnedSlabIsNeverReusedBeforeItsSnapshotIsReleased() {
        EvidenceShare share = TestVoice.share(4L * Slab.BYTES);
        SlabPool pool = new SlabPool(share, 4);
        SpeakerRing ring = new SpeakerRing(pool, 30_000);
        for (long at = 0; at < 1_000; at += 20) ring.append(at, VoicePacketFlags.NONE, TestVoice.packet((int) at, 100), 0, 100);
        RingSnapshot snapshot = ring.snapshot(0, 1_000);
        List<Long> before = new ArrayList<>();
        snapshot.visit((arrival, flags, data, offset, length) -> before.add(arrival + data[offset + 1]));

        ring.evict(Long.MAX_VALUE);
        SpeakerRing other = new SpeakerRing(pool, 30_000);
        for (long at = 0; at < 10_000; at += 20) other.append(at, VoicePacketFlags.NONE, TestVoice.packet(7, 100), 0, 100);
        List<Long> after = new ArrayList<>();
        snapshot.visit((arrival, flags, data, offset, length) -> after.add(arrival + data[offset + 1]));

        assertEquals(before, after);
        assertEquals(0, pool.idleSlabs());
        snapshot.release();
        assertEquals(1, pool.idleSlabs());
    }

    private static final BufferRank[] RANKS = {BufferRank.EVERYONE, BufferRank.FLAGGED, BufferRank.REPORTED, BufferRank.STAFF};

    @Test
    void theBudgetAndTheWindowHoldUnderRandomTraffic() {
        for (long seed = 1; seed <= 25; seed++) {
            Random random = new Random(seed);
            EvidenceShare share = TestVoice.share((2L + random.nextInt(12)) * Slab.BYTES);
            VoiceRecorder recorder = new VoiceRecorder(TestVoice.evidence(30 + random.nextInt(60)), share, TestVoice.output(Paths.get(".")),
                    Logger.getAnonymousLogger(), () -> 0L);
            int speakers = 1 + random.nextInt(12);
            for (int s = 0; s < speakers; s++) {
                UUID uuid = TestVoice.uuid(s);
                recorder.noticed(uuid, TestVoice.name(uuid));
                recorder.rank(uuid, RANKS[random.nextInt(RANKS.length)]);
            }
            long now = TestVoice.START_MS;
            for (int step = 0; step < 6_000; step++) {
                now += random.nextInt(25);
                int length = 1 + random.nextInt(VoiceLimits.MAX_PLASMO_PACKET_BYTES);
                byte[] packet = TestVoice.packet(step, length);
                recorder.onPacket(TestVoice.uuid(random.nextInt(speakers)), packet, 0, length, VoicePacketFlags.NONE, now);
                if (random.nextInt(500) == 0) recorder.departed(TestVoice.uuid(random.nextInt(speakers)), now);
                if (random.nextInt(200) == 0) {
                    share.request((1L + random.nextInt(12)) * Slab.BYTES);
                    recorder.maintain(now);
                }
                assertTrue(share.usedBytes() <= share.limitBytes(), "seed " + seed + " step " + step + " used " + share.usedBytes());
                if (step % 250 == 0) {
                    recorder.maintain(now);
                    long cutoff = now - recorder.policy().windowMs();
                    for (int s = 0; s < speakers; s++) {
                        Speaker state = recorder.speaker(TestVoice.uuid(s));
                        SpeakerRing ring = state == null ? null : state.ring();
                        if (ring == null) continue;
                        for (long arrival : arrivals(ring)) assertTrue(arrival >= cutoff, "seed " + seed + " kept a record past the window");
                    }
                }
            }
            recorder.close();
            assertEquals(0, share.usedBytes(), "seed " + seed);
        }
    }

    private static List<Long> arrivals(SpeakerRing ring) {
        List<Long> arrivals = new ArrayList<>();
        ring.visit(Long.MIN_VALUE, Long.MAX_VALUE, (arrival, flags, data, offset, length) -> arrivals.add(arrival));
        return arrivals;
    }
}
