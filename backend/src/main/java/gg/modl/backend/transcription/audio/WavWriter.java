package gg.modl.backend.transcription.audio;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

public final class WavWriter {
    public static final int SAMPLE_RATE = 16_000;
    public static final int HEADER_BYTES = 44;
    public static final int BYTES_PER_SECOND = SAMPLE_RATE * 2;
    private static final short PCM = 1;
    private static final short MONO = 1;
    private static final short BITS = 16;

    private WavWriter() {
    }

    public static long secondsFitting(long maxBytes) {
        return Math.max(0, (maxBytes - HEADER_BYTES) / BYTES_PER_SECOND);
    }

    public static byte[] mono16(short[] samples, int count) {
        int dataBytes = count * 2;
        ByteBuffer wav = ByteBuffer.allocate(HEADER_BYTES + dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        wav.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + dataBytes).put("WAVE".getBytes(StandardCharsets.US_ASCII));
        wav.put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort(PCM).putShort(MONO).putInt(SAMPLE_RATE)
            .putInt(SAMPLE_RATE * 2).putShort((short) 2).putShort(BITS);
        wav.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(dataBytes);
        for (int index = 0; index < count; index++) {
            wav.putShort(samples[index]);
        }
        return wav.array();
    }
}
