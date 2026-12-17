package gg.modl.minecraft.replay.recording;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.zip.DataFormatException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CodecPoolTest {
    @Test
    void pooledCodecsAreReusedAndEndedOnClose() throws DataFormatException {
        DeflaterPool deflaters = new DeflaterPool(1);
        InflaterPool inflaters = new InflaterPool(1);
        byte[] raw = new byte[10_000];
        Arrays.fill(raw, (byte) 7);

        RawPacket packet = RawPacket.compress(RawPacket.CHUNK_DATA, raw, deflaters);
        assertArrayEquals(raw, packet.inflate(inflaters));
        assertArrayEquals(raw, packet.inflate(inflaters));
        assertEquals(1, deflaters.idleCount());
        assertEquals(1, inflaters.idleCount());

        deflaters.close();
        inflaters.close();
        assertEquals(0, deflaters.idleCount());
        assertEquals(0, inflaters.idleCount());
        assertArrayEquals(raw, RawPacket.compress(RawPacket.CHUNK_DATA, raw, deflaters).inflate(inflaters));
        assertEquals(0, deflaters.idleCount());
        assertEquals(0, inflaters.idleCount());
    }

    @Test
    void anIdleCodecIsHandedOutAgainAndTheSurplusIsEnded() {
        List<String> ended = new ArrayList<>();
        int[] created = {0};
        CodecPool<String> pool = new CodecPool<>(1, () -> "codec" + created[0]++, codec -> { }, ended::add);

        String first = pool.acquire();
        String second = pool.acquire();
        pool.recycle(first);
        pool.recycle(second);

        assertEquals(Arrays.asList("codec1"), ended);
        assertSame(first, pool.acquire());
    }

    @Test
    void anOutputLargerThanTheKeptBufferRoundTripsAndTheCompressorShrinksBack() throws DataFormatException {
        Compressor compressor = new Compressor();
        byte[] incompressible = new byte[Compressor.MAX_KEPT_OUTPUT_BYTES * 2];
        new Random(7).nextBytes(incompressible);

        byte[] compressed = compressor.deflate(incompressible);
        compressor.reset();
        InflaterPool inflaters = new InflaterPool(1);
        assertArrayEquals(incompressible, inflaters.inflate(compressed, incompressible.length));
        assertEquals(Compressor.INITIAL_OUTPUT_BYTES, compressor.outputCapacity());

        byte[] small = new byte[100];
        Arrays.fill(small, (byte) 3);
        assertArrayEquals(small, inflaters.inflate(compressor.deflate(small), small.length));
        compressor.reset();
        assertEquals(Compressor.INITIAL_OUTPUT_BYTES, compressor.outputCapacity());
        compressor.end();
    }

    @Test
    void aTruncatedPacketIsRefusedAndTheInflaterStaysUsable() throws DataFormatException {
        DeflaterPool deflaters = new DeflaterPool(1);
        InflaterPool inflaters = new InflaterPool(1);
        byte[] raw = new byte[4096];
        new Random(3).nextBytes(raw);
        byte[] compressed = deflaters.deflate(raw);

        assertThrows(DataFormatException.class, () -> inflaters.inflate(Arrays.copyOf(compressed, compressed.length / 2), raw.length));
        assertArrayEquals(raw, inflaters.inflate(compressed, raw.length));
        assertEquals(1, inflaters.idleCount());
    }
}
